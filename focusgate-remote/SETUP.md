# Cài đặt phần theo dõi & duyệt từ xa (Firebase)

Bạn cần một dự án Firebase (miễn phí ở mức nhỏ) bằng tài khoản Google.

## 1. Tạo dự án
1. Vào https://console.firebase.google.com → Add project.
2. Trong dự án: bật **Authentication** → Sign-in method → bật **Google**.
3. Bật **Firestore Database** → Create database → chọn chế độ Production.

## 2. Nạp luật bảo mật và trang web
Trên máy tính (đã cài Node.js):
```
npm install -g firebase-tools
firebase login
cd focusgate-remote
firebase use --add            # chọn dự án vừa tạo
firebase deploy --only firestore:rules,hosting
```
Sau khi deploy, Firebase cho bạn một địa chỉ web (…web.app). Mở trên Safari iPhone,
bấm Chia sẻ → Thêm vào MH chính để dùng như một app.

## 3. Cấu hình trang web
1. Firebase console → Project settings → Your apps → thêm **Web app**, copy đoạn config.
2. Chép `web/firebase-config.example.js` thành `web/firebase-config.js`, dán config vào,
   rồi deploy lại hosting. Lần đầu bạn đăng nhập Google sẽ tự thành phụ huynh (parent).

## 4. Ghép máy con
1. Trên máy con mở Focus Gate → "Kết nối theo dõi từ xa" → hiện **mã 6 số**.
2. Trên trang web, nhập mã đó để ghép. Xong, bạn thấy trạng thái và yêu cầu của máy con.

## Chi phí & riêng tư
- Mức dùng của một gia đình gần như chắc chắn nằm trong hạn mức miễn phí của Firebase.
- Dữ liệu (trạng thái, yêu cầu, thời gian dùng app) nằm trên cloud Google trong dự án của bạn.
  Không có nội dung tin nhắn, không vị trí. Chỉ phụ huynh đăng nhập mới xem được.
