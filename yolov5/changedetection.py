import os
import cv2
import time
import pathlib
import requests
from datetime import datetime
from dotenv import load_dotenv

load_dotenv(pathlib.Path(__file__).resolve().parent / '.env')

class ChangeDetection:
    result_prev = []
    HOST= 'https://amymoon07.pythonanywhere.com' # 'http://127.0.0.1:8000'
    username= os.getenv('DJANGO_USERNAME')
    password = os.getenv('DJANGO_PASSWORD')
    token = ''
    title = ''
    text = ''
     
    DELAY = 1.0           # 최소 전송 간격 (1초 딜레이)
    last_sent_time = 0.0  # 마지막 전송 시각 기록

    def __init__(self, names):
        self.result_prev = [0 for i in range(len(names))]
        self.last_sent_time = 0.0  # 인스턴스 변수로 확실하게 초기화
        self.DELAY = 1.0           # 1초 대기 설정
        res = requests.post(self.HOST + '/api-token-auth/', {
            'username': self.username,
            'password': self.password,
        })
        res.raise_for_status()
        self.token = res.json()['token'] #토큰 저장
        print(self.token)

    def add(self, names, detected_current, save_dir, image):
        self.title = ''
        self.text = ''
        change_flag = 0 #변화 감지 플레그
        i = 0
        while i < len(self.result_prev):
            if self.result_prev[i]==0 and detected_current[i]==1 :
                change_flag = 1
                self.title = names[i]
                self.text += names[i] + ", "
            i += 1

        self.result_prev = detected_current[:] # 객체 검출 상태 저장

        if change_flag == 1:
            current_time = time.time()
            elapsed = current_time - self.last_sent_time
            
            # 1초 이상 지났을 때만 전송 
            if elapsed >= self.DELAY:
                self.last_sent_time = current_time
                print(f"[Sent] {elapsed:.2f}s elapsed since last send")
                self.send(save_dir, image)
            else:
                print(f"[Skipped - Cooldown] {elapsed:.2f}s elapsed (< 1.0s)")

    def send(self, save_dir, image):
        now= datetime.now()
        now.isoformat()

        today = datetime.now()
        save_path= os.getcwd() / save_dir/ 'detected' / str(today.year) / str(today.month) / str(today.day) 
        pathlib.Path(save_path).mkdir(parents=True, exist_ok=True)
        
        full_path = save_path / '{0}-{1}-{2}-{3}.jpg'.format(today.hour,today.minute,today.second,today.microsecond)
        
        dst = cv2.resize(image, dsize=(320, 240), interpolation=cv2.INTER_AREA)
        # 이미지에 현재 시간 텍스트 그리기 추가
        time_str = today.strftime('%Y-%m-%d %H:%M:%S')
        cv2.putText(dst, time_str, (10, 25), cv2.FONT_HERSHEY_SIMPLEX, 0.6, (0, 0, 255), 2)
        cv2.imwrite(full_path, dst)

        # 인증이필요한요청에아래의headers를붙임
        headers = {'Authorization' : 'JWT ' + self.token, 'Accept' : 'application/json'}

        # Post Create
        data= {
            'author': 1,
            'title' : self.title, 
            'text' : self.text, 
            'created_date' : now, 
            'published_date' : now
        }
        file = {'image' : open(full_path, 'rb')}
        res= requests.post(self.HOST + '/api_root/Post/', data=data, files=file, headers=headers)
        print(res)