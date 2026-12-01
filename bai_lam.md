# Bài làm CinemaBox – Database + Backend

Họ tên:
Mã sinh viên:
Lớp:

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [ ] I1  - [ ] I2  - [ ] I3  - [ ] Endpoint GET /api/bookings/{id}
- [ ] F1  - [ ] F2  - [ ] F3  - [ ] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có):

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

- **Cách chọn**: Sử dụng khóa bi quan (`@Lock(LockModeType.PESSIMISTIC_WRITE)` trên `ShowtimeRepository.findByIdForUpdate`) kết hợp `@Transactional` trong `BookingService` và ràng buộc `CONSTRAINT chk_showtimes_available_seats CHECK (available_seats >= 0)` trong `schema.sql`.
- **Vì sao**: Khi nhiều luồng cùng đặt vé vào một suất chiếu, `SELECT ... FOR UPDATE` tuần tự hóa quyền đọc/cập nhật số ghế của suất chiếu đó (kết hợp `LOCK_TIMEOUT=10000` đã cấu hình sẵn), đảm bảo không bị race condition (check-then-act), không phải retry phức tạp như optimistic lock khi xung đột cao, và giữ `available_seats` luôn >= 0 ở cả tầng ứng dụng lẫn CSDL.
- **Kiểm chứng**: Viết 2 test đa luồng (`ExecutorService` + `CountDownLatch`) trong `BookingApiTest`: `datVeDongThoiKhongBanVuotGhe` (15 luồng tranh 10 ghế) và `datVeDongThoiLanThanhToanLoiVanDungMaVaDuLieu` (10 luồng vừa hợp lệ vừa quá hạn mức thanh toán).

### Cách bạn hoàn tác khi thanh toán lỗi

- Toàn bộ `BookingService.createBooking` nằm trong một `@Transactional`. Nếu `PaymentGateway.charge(...)` ném `PaymentFailedException` (một `RuntimeException`), Spring tự động rollback toàn bộ transaction và giải phóng khóa dòng trên `showtimes`; `available_seats` giữ nguyên và không có bản ghi `bookings` nào được lưu.
- `GlobalExceptionHandler` bắt `PaymentFailedException` và trả về HTTP `402` với `error = "PAYMENT_FAILED"` theo đúng cấu trúc `ApiError`.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

Lớp test: `vn.rikkei.cinemabox.BookingApiTest` (`src/test/java/vn/rikkei/cinemabox/BookingApiTest.java`):

1. `datVeThanhCongChoKhachStandardVaGoldGiam15PhanTramLamTronXuong`: kiểm tra `POST /api/bookings` trả `201`, giảm 15% làm tròn xuống tới đồng cho khách `GOLD`, lưu `paymentRef`, `status = CONFIRMED` và trừ `available_seats`.
2. `loiValidationKhiThieuTruongHoacQuantityNgoaiKhoang`: kiểm tra thiếu trường hoặc `quantity` ngoài `[1..8]` trả `400 VALIDATION_FAILED` kèm `details`.
3. `loi404KhiKhachHoacSuatChieuKhongTonTai`: kiểm tra `customerId` hoặc `showtimeId` không tồn tại trả `404 NOT_FOUND`.
4. `loi409KhiKhongDuGheVaKhongThayDoiDuLieu`: kiểm tra đặt quá số ghế còn lại trả `409 NOT_ENOUGH_SEATS` và không đổi dữ liệu.
5. `thanhToanBiTuChoiHoanTacGheVaKhongTaoVeConfirmed`: kiểm tra tổng tiền > 1.000.000đ bị từ chối trả `402 PAYMENT_FAILED`, hoàn tác ghế và không tạo vé `CONFIRMED`.
6. `huyVeThanhCongHoanGheVaChanHuyLai`: kiểm tra `POST /api/bookings/{id}/cancel` hoàn ghế và đổi sang `CANCELLED` (`200`), huỷ lại lần 2 trả `409 INVALID_STATE`, vé không tồn tại trả `404 NOT_FOUND`.
7. `datVeDongThoiKhongBanVuotGhe`: 15 luồng đặt đồng thời vào suất chiếu 10 ghế, kiểm tra đúng 5 vé thành công (`201`), 10 bị từ chối (`409`), `available_seats == 0`.
8. `datVeDongThoiLanThanhToanLoiVanDungMaVaDuLieu`: 10 luồng đặt đồng thời lẫn yêu cầu vượt hạn mức `1.000.000đ`, kiểm tra số ghế ban đầu = số ghế còn lại + tổng vé `CONFIRMED` và mọi vé `CONFIRMED` đều có `paymentRef`.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Cách thiết kế `POST /api/bookings` an toàn khi nhiều người đặt cùng lúc và rollback khi thanh toán lỗi | Dùng `@Transactional` + `@Lock(LockModeType.PESSIMISTIC_WRITE)` trên `Showtime`, kiểm tra ghế, gọi `PaymentGateway.charge`, rồi trừ ghế và lưu `Booking` | **Giữ** cấu trúc `@Transactional` + `PESSIMISTIC_WRITE` vì phù hợp với `BookingRepository.findByIdForUpdate` và `LOCK_TIMEOUT=10000` có sẵn; **sửa** phép tính giảm giá `GOLD` sang số nguyên `(baseAmount * 85L) / 100L` để tránh sai số dấu phẩy động. |
| 2 | Cách xử lý lỗi validation, lỗi thanh toán và lỗi trạng thái theo chuẩn `ApiError` | Bổ sung handler cho `MethodArgumentNotValidException`, `PaymentFailedException`, `NotEnoughSeatsException`, `InvalidBookingStateException` trong `GlobalExceptionHandler` | **Giữ** và bổ sung thêm `HttpMessageNotReadableException` để tránh trả `500` khi JSON đầu vào sai định dạng; kiểm chứng bằng test `loiValidationKhiThieuTruongHoacQuantityNgoaiKhoang` và `thanhToanBiTuChoiHoanTacGheVaKhongTaoVeConfirmed`. |
| 3 | Cách bổ sung phần nâng cao Junior+ (huỷ vé và ràng buộc DB) | Thêm `POST /api/bookings/{id}/cancel` và `CHECK (available_seats >= 0)` trong `schema.sql` | **Giữ**, đảm bảo thứ tự khóa `Booking` trước `Showtime` trong `cancelBooking` (trong khi `createBooking` chỉ khóa `Showtime`) nên không gây deadlock; kiểm chứng bằng `huyVeThanhCongHoanGheVaChanHuyLai`. |
