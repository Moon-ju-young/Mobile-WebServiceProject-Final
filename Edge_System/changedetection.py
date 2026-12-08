import os
import cv2
import json
import time
import asyncio
import pathlib
import threading
import requests
import websockets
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
     
    PHONE_HOLD_DURATION = 3.0   # 휴대폰 연속 감지 기준 시간 (3초)
    STUDY_GRACE_DURATION = 2.0  # 집중 끊김 깜빡임 보정 유예 시간 (2초)
    WS_PORT = 8765              # WebSocket 알림 서버 포트

    def __init__(self, names):
        items = list(names.items()) if isinstance(names, dict) else list(enumerate(names))
        self.person_idx = next((i for i, n in items if n == 'person'), None)
        self.phone_idx = next((i for i, n in items if n in ('cell phone', 'phone')), None)
        self.phone_start_time = None
        self.phone_sent = False

        self.is_studying = False
        self.study_start_ts = None
        self.unfocused_since_ts = None

        self.ws_clients = set()
        self.ws_loop = None
        threading.Thread(target=self._start_ws_server, daemon=True).start()

        res = requests.post(self.HOST + '/api-token-auth/', {
            'username': self.username,
            'password': self.password,
        })
        res.raise_for_status()
        self.token = res.json()['token'] #토큰 저장
        print(self.token)

    @staticmethod
    def _sec_of_day(ts):
        dt = datetime.fromtimestamp(ts)
        return dt.hour * 3600 + dt.minute * 60 + dt.second

    def _ws_send_all(self, payload):
        if self.ws_loop is not None and self.ws_clients:
            msg = json.dumps(payload, ensure_ascii=False)
            self.ws_loop.call_soon_threadsafe(websockets.broadcast, self.ws_clients, msg)

    def _start_ws_server(self):
        async def handler(websocket):
            self.ws_clients.add(websocket)
            print(f"[WebSocket] Client connected ({len(self.ws_clients)} active)")
            try:
                if self.is_studying and self.study_start_ts is not None:
                    now_ts = time.time()
                    sync_msg = json.dumps({
                        "type": "start",
                        "start": self._sec_of_day(self.study_start_ts),
                        "elapsed": max(0, int(round(now_ts - self.study_start_ts)))
                    }, ensure_ascii=False)
                    await websocket.send(sync_msg)
                await websocket.wait_closed()
            finally:
                self.ws_clients.discard(websocket)
                print(f"[WebSocket] Client disconnected ({len(self.ws_clients)} active)")

        async def main():
            self.ws_loop = asyncio.get_running_loop()
            async with websockets.serve(handler, "0.0.0.0", self.WS_PORT):
                print(f"[WebSocket] Server running on ws://0.0.0.0:{self.WS_PORT}")
                await asyncio.Future()

        asyncio.run(main())

    def _update_study(self, current_time, has_person, has_phone):
        is_focus = has_person and not has_phone

        if is_focus:
            self.unfocused_since_ts = None
            if not self.is_studying:
                self.is_studying = True
                self.study_start_ts = current_time
                start_sec = self._sec_of_day(current_time)
                self._ws_send_all({"type": "start", "start": start_sec, "elapsed": 0})
                print(f"[Study] Started at {start_sec}s")
        elif self.is_studying:
            if self.unfocused_since_ts is None:
                self.unfocused_since_ts = current_time
            elif (current_time - self.unfocused_since_ts) >= self.STUDY_GRACE_DURATION:
                end_ts = self.unfocused_since_ts
                start_sec = self._sec_of_day(self.study_start_ts)
                duration = max(0, int(round(end_ts - self.study_start_ts)))
                end_sec = min(86400, start_sec + duration)
                self.is_studying = False
                self.study_start_ts = None
                self.unfocused_since_ts = None
                self._ws_send_all({"type": "stop", "start": start_sec, "end": end_sec})
                print(f"[Study] Stopped ({duration}s)")

    def add(self, names, detected_current, save_dir, image):
        has_person = self.person_idx is not None and detected_current[self.person_idx] == 1
        has_phone = self.phone_idx is not None and detected_current[self.phone_idx] == 1
        current_time = time.time()

        self._update_study(current_time, has_person, has_phone)

        if not (has_person and has_phone):
            self.phone_start_time = None
            self.phone_sent = False
            return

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

        # 연결된 모바일 클라이언트로 실시간 WebSocket 알림 전송
        alert_msg = f"[{time_str}] 휴대폰을 내려놓으세요!"
        self._ws_send_all({"type": "alert", "msg": alert_msg})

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
        with open(full_path, 'rb') as img_file:
            res = requests.post(self.HOST + '/api_root/Post/', data=data, files={'image': img_file}, headers=headers)
        print(res)