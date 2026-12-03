import os
import cv2
import time
import pathlib
import requests
from datetime import datetime
from dotenv import load_dotenv

load_dotenv(pathlib.Path(__file__).resolve().parent / '.env')

class ChangeDetection:
    HOST= 'https://amymoon07.pythonanywhere.com' # 'http://127.0.0.1:8000'
    username= os.getenv('DJANGO_USERNAME')
    password = os.getenv('DJANGO_PASSWORD')
    token = ''
    title = ''
    text = ''
     
    PHONE_HOLD_DURATION = 3.0  # 휴대폰 연속 감지 기준 시간 (3초)

    def __init__(self, names):
        items = list(names.items()) if isinstance(names, dict) else list(enumerate(names))
        self.person_idx = next((i for i, n in items if n == 'person'), None)
        self.phone_idx = next((i for i, n in items if n in ('cell phone', 'phone')), None)
        self.phone_start_time = None
        self.phone_sent = False
        res = requests.post(self.HOST + '/api-token-auth/', {
            'username': self.username,
            'password': self.password,
        })
        res.raise_for_status()
        self.token = res.json()['token'] #토큰 저장
        print(self.token)

    def add(self, names, detected_current, save_dir, image):
        has_person = self.person_idx is not None and detected_current[self.person_idx] == 1
        has_phone = self.phone_idx is not None and detected_current[self.phone_idx] == 1

        if not (has_person and has_phone):
            self.phone_start_time = None
            self.phone_sent = False
            return

        current_time = time.time()
        if self.phone_start_time is None:
            self.phone_start_time = current_time
            return

        phone_duration = current_time - self.phone_start_time
        if phone_duration >= self.PHONE_HOLD_DURATION and not self.phone_sent:
            self.title = names[self.phone_idx]
            self.text = f"person, {names[self.phone_idx]} ({phone_duration:.1f}s)"
            self.phone_sent = True
            print(f"[Sent] person + {names[self.phone_idx]} detected for {phone_duration:.2f}s")
            self.send(save_dir, image)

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