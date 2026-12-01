package vn.rikkei.cinemabox.booking;

/** Ném ra khi trạng thái vé không hợp lệ cho thao tác hiện tại. */
public class InvalidBookingStateException extends RuntimeException {

    public InvalidBookingStateException(String message) {
        super(message);
    }
}
