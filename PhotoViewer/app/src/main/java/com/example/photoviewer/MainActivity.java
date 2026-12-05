package com.example.photoviewer;


import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

public class MainActivity extends AppCompatActivity {
    private static final int MY_PERMISSIONS_REQUEST_WRITE_EXTERNAL_STORAGE = 1;
    private static final String TAG = "PhotoViewerWS";
    private static final String CHANNEL_ID = "phone_detect_alert_channel";

    ImageView imgView;
    TextView textView;
    String site_url = "http://10.0.2.2:8000"; // "https://amymoon07.pythonanywhere.com";
    JSONObject post_json;
    String imageUrl = null;
    Bitmap bmImg = null;

    CloadImage taskDownload;
    PutPost taskUpload;

    private OkHttpClient wsClient;
    private WebSocket webSocket;
    private final Handler reconnectHandler = new Handler(Looper.getMainLooper());
    private boolean isActivityDestroyed = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        createNotificationChannel();
        requestNeededPermissions();
        connectWebSocket();

//imgView = (ImageView) findViewById(R.id.imgView);
        textView = (TextView)findViewById(R.id.textView);
    }

    private void requestNeededPermissions() {
        List<String> needed = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (Build.VERSION.SDK_INT >= 37 &&
                checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK")
                        != PackageManager.PERMISSION_GRANTED) {
            needed.add("android.permission.ACCESS_LOCAL_NETWORK");
        }
        if (!needed.isEmpty()) {
            requestPermissions(needed.toArray(new String[0]), 100);
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "휴대폰 감지 알림",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Edge(YOLOv5) 휴대폰 3초 이상 감지 실시간 알림");
            channel.enableVibration(true);
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private void connectWebSocket() {
        if (isActivityDestroyed) return;

        String wsUrl = BuildConfig.WS_URL;
        if (wsUrl == null || wsUrl.isEmpty() || wsUrl.contains("YOUR_PC_IP")) {
            Log.w(TAG, "WS_URL이 아직 설정되지 않았습니다. local.properties의 WS_URL을 확인하세요.");
            return;
        }
        if (!wsUrl.startsWith("ws://") && !wsUrl.startsWith("wss://")) {
            wsUrl = "ws://" + wsUrl;
        }

        if (wsClient == null) {
            wsClient = new OkHttpClient.Builder()
                    .pingInterval(15, TimeUnit.SECONDS)
                    .build();
        }
        if (webSocket != null) {
            webSocket.cancel();
        }

        Request request = new Request.Builder().url(wsUrl).build();
        webSocket = wsClient.newWebSocket(request, new WebSocketListener() {
            @Override
            public void onOpen(WebSocket webSocket, Response response) {
                Log.i(TAG, "WebSocket connected");
            }

            @Override
            public void onMessage(WebSocket webSocket, String text) {
                Log.i(TAG, "Alert received: " + text);
                showPushNotification(text);
            }

            @Override
            public void onClosed(WebSocket webSocket, int code, String reason) {
                scheduleReconnect();
            }

            @Override
             public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                Log.w(TAG, "WebSocket disconnected, retrying in 3s: " + t.getMessage());
                scheduleReconnect();
            }
        });
    }

    private void scheduleReconnect() {
        if (isActivityDestroyed) return;
        reconnectHandler.removeCallbacksAndMessages(null);
        reconnectHandler.postDelayed(this::connectWebSocket, 3000);
    }

    private void showPushNotification(String message) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "POST_NOTIFICATIONS 권한이 없어 알림을 표시할 수 없습니다.");
            return;
        }

        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("객체 감지 알림")
                .setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true);

        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) {
            int notificationId = (int) (System.currentTimeMillis() & 0xfffffff);
            manager.notify(notificationId, builder.build());
        }
    }

    @Override
    protected void onDestroy() {
        isActivityDestroyed = true;
        reconnectHandler.removeCallbacksAndMessages(null);
        if (webSocket != null) {
            webSocket.close(1000, "Activity destroyed");
            webSocket = null;
        }
        super.onDestroy();
    }

    public void onClickDownload(View v) {
//...생략...
        if (taskDownload != null && taskDownload.getStatus() == AsyncTask.Status.RUNNING) {
            taskDownload.cancel(true);
        }

        taskDownload = new CloadImage();

        taskDownload.execute(site_url + "/api_root/Post/");
        Toast.makeText(getApplicationContext(), "Download", Toast.LENGTH_LONG).show();
    }

    public void onClickUpload(View v) {
//...여기에 코드추가...
        if (taskUpload != null && taskUpload.getStatus() == AsyncTask.Status.RUNNING) {
            taskUpload.cancel(true);
        }
        // 샘플 파란색 이미지 생성
        Bitmap bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888);
        new Canvas(bitmap).drawColor(Color.BLUE);

        taskUpload = new PutPost("테스트 제목", "테스트 내용입니다.", bitmap);
        taskUpload.execute(site_url + "/api_root/Post/");

        Toast.makeText(getApplicationContext(), "Upload", Toast.LENGTH_LONG).show();
    }

    private class CloadImage extends AsyncTask<String, Integer, List<ImageAdapter.Post>> {
        @Override
        protected List<ImageAdapter.Post> doInBackground(String... urls) {
            List<ImageAdapter.Post> postList = new ArrayList<>();

            try {
                String apiUrl = urls[0];
                String token = BuildConfig.DJANGO_TOKEN;
                URL urlAPI = new URL(apiUrl);
                HttpURLConnection conn = (HttpURLConnection) urlAPI.openConnection();
                conn.setRequestProperty("Authorization", "Token " + token);
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                int responseCode = conn.getResponseCode();
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    InputStream is = conn.getInputStream();
                    BufferedReader reader = new BufferedReader(new InputStreamReader(is));
                    StringBuilder result = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        result.append(line);
                    }
                    is.close();

                    String strJson = result.toString();
                    JSONArray aryJson = new JSONArray(strJson);

                    // 배열내모든 게시글(제목, 내용, 이미지) 다운로드
                    for (int i = 0; i < aryJson.length(); i++) {
                        post_json = (JSONObject) aryJson.get(i);
                        String title = post_json.optString("title", "");
                        String text = post_json.optString("text", "");
                        imageUrl = post_json.optString("image", "");

                        if (!imageUrl.equals("")) {
                            URL myImageUrl = new URL(imageUrl);
                            conn = (HttpURLConnection) myImageUrl.openConnection();
                            InputStream imgStream = conn.getInputStream();
                            Bitmap imageBitmap = BitmapFactory.decodeStream(imgStream);
                            postList.add(new ImageAdapter.Post(title, text, imageBitmap));
                            imgStream.close();
                        }
                    }
                }
            } catch (IOException | JSONException e) {
                e.printStackTrace();
            }

            return postList;
        }

        @Override
        protected void onPostExecute(List<ImageAdapter.Post> posts) {
            if (posts.isEmpty()) {
                textView.setText("불러올 이미지가없습니다.");
            } else {
                textView.setText("이미지 로드성공!");
                RecyclerView recyclerView = findViewById(R.id.recyclerView);
                ImageAdapter adapter = new ImageAdapter(posts);
                recyclerView.setLayoutManager(new LinearLayoutManager(MainActivity.this));
                recyclerView.setAdapter(adapter);
            }
        }
    }

    private class PutPost extends AsyncTask<String, Void, Boolean> {
    //...여기에 코드추가...
        private String title, text;
        private Bitmap bitmap;

        public PutPost(String title, String text, Bitmap bitmap) {
            this.title = title;
            this.text = text;
            this.bitmap = bitmap;
        }

        @Override
        protected Boolean doInBackground(String... urls) {
            String boundary = "----Boundary" + System.currentTimeMillis();
            String token = BuildConfig.DJANGO_TOKEN;

            try {
                String now = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", java.util.Locale.US).format(new java.util.Date());
                HttpURLConnection conn = (HttpURLConnection) new URL(urls[0]).openConnection();
                conn.setDoOutput(true);
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Authorization", "Token " + token);
                conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);

                OutputStream out = conn.getOutputStream();

                // 1. author, title, text 필드 루프 전송
                String[] keys = {"author", "title", "text", "created_date", "published_date"};
                String[] values = {"1", title, text, now, now};
                for (int i = 0; i < keys.length; i++) {
                    String part = "--" + boundary + "\r\n" +
                            "Content-Disposition: form-data; name=\"" + keys[i] + "\"\r\n\r\n" +
                            values[i] + "\r\n";
                    out.write(part.getBytes("UTF-8"));
                }

                // 2. 이미지 바이너리 전송
                String imgPart = "--" + boundary + "\r\n" +
                        "Content-Disposition: form-data; name=\"image\"; filename=\"upload.jpg\"\r\n" +
                        "Content-Type: image/jpeg\r\n\r\n";
                out.write(imgPart.getBytes("UTF-8"));

                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, baos);
                out.write(baos.toByteArray());
                out.write("\r\n".getBytes("UTF-8"));

                // 3. 전송 마감
                out.write(("--" + boundary + "--\r\n").getBytes("UTF-8"));
                out.flush();
                out.close();

                int code = conn.getResponseCode();
                return (code == 201 || code == 200);
            } catch (Exception e) {
                e.printStackTrace();
                return false;
            }
        }
    }
}
