# Focus Gate – Theo dõi & duyệt lệnh từ xa

Thêm khả năng: con trai gửi yêu cầu mở app, bạn duyệt/từ chối từ iPhone (trang web),
và bạn xem được trạng thái + thời gian sử dụng từ xa. Firebase làm trung gian.

## Nguyên tắc an toàn (quan trọng)
1. **Con trai KHÔNG tự duyệt được.** Chỉ tài khoản cha/mẹ (role=parent) mới đổi được
   quyết định của yêu cầu và ghi vào "lệnh mong muốn". Luật Firestore chặn thiết bị làm việc này,
   kể cả khi con trai lấy được khoá đăng nhập của app trên máy.
2. **Mạng chỉ là lớp thêm vào.** Nếu mất mạng, Focus Gate trên máy con vẫn chặn/mở theo
   trạng thái đã lưu trong máy. Duyệt từ xa chỉ thêm, không thay thế khoá cục bộ.
3. **Thu thập tối thiểu.** Chỉ đồng bộ: trạng thái cổng, danh sách cho phép, yêu cầu mở app,
   và thời gian dùng app (tên app + số giây). Không nội dung tin nhắn, không vị trí.

## Vai trò
- **parent**: bạn, đăng nhập trang web (Google hoặc email). Xem tất cả, duyệt, điều khiển.
- **device**: máy con trai, đăng nhập ẩn danh (anonymous) một lần, được bạn "ghép đôi".

## Cấu trúc dữ liệu (Firestore)
```
families/{fid}
  meta: { createdBy, createdAt }
  members/{uid}        -> { role: "parent" }                 # ai được vào gia đình
  pairing/{code}       -> { deviceUid, createdAt }           # mã ghép đôi tạm thời
  devices/{did}
    deviceUid          -> uid ẩn danh của máy con (đã ghép)
    reported: {                                              # máy con GHI, bạn ĐỌC
      gateOn, allowed[], passes{pkg:expiry}, openAllUntil,
      appLabels{pkg:tên}, battery, updatedAt
    }
    desired: {                                               # bạn GHI, máy con ĐỌC & áp dụng
      allowed[], extraPasses{pkg:expiry}, openAllUntil, gateOn, rev
    }
    usage/{yyyymmdd} -> { apps:{pkg:seconds}, total, updatedAt }   # máy con GHI, bạn ĐỌC
  requests/{rid} -> {                                         # máy con TẠO; bạn QUYẾT ĐỊNH
    pkg, label, minutes, state:"pending|approved|denied",
    createdAt, decidedAt, decidedBy, appliedAt
  }
```

## Luồng "xin mở app → duyệt"
1. Máy con: con bấm "Xin mở [app] 30 phút" → tạo `requests/{rid}` state=pending.
2. Trang web của bạn: hiện yêu cầu + nút Duyệt/Từ chối (nhận tức thì qua listener).
3. Bạn bấm Duyệt → ghi state=approved (chỉ parent ghi được).
4. Máy con nghe thấy approved → tự `grantPass(pkg, minutes)` (mở app đúng thời gian),
   rồi ghi appliedAt. Hết giờ tự chặn lại như thường.

## Luồng "điều khiển từ xa"
- Bạn đổi danh sách cho phép / mở cả máy 30 phút / tắt cổng trên web → ghi vào `desired`.
- Máy con nghe `desired`, đối chiếu và áp dụng (giống "device shadow" của IoT).

## Thành phần
- `firestore.rules` – luật bảo mật (triển khai bằng Firebase CLI).
- `web/` – trang cho bạn (Firebase JS SDK; chạy trên Safari iPhone; deploy bằng Firebase Hosting).
- (Bước sau) lớp mạng trong app Android Focus Gate: đăng nhập ẩn danh, đẩy reported/usage,
  tạo request, nghe approved + desired.

## Giới hạn
- Cần bạn tạo một dự án Firebase (tài khoản Google) và dán cấu hình vào.
- Không test được hai máy ở phiên này; cần hai điện thoại online thật.
- Con trai có thể gửi số liệu sử dụng sai lệch (chỉ ảnh hưởng phần theo dõi, không mở được app).
