package vn.rikkei.cinemabox.booking;

public class BookingDetailResponse {
    private Long id;
    private String customerName;
    private String movieTitle;
    private String startTime;
    private Integer quantity;
    private Long totalAmount;
    private String status;

    public BookingDetailResponse(Long id, String customerName, String movieTitle, String startTime,
                                 Integer quantity, Long totalAmount, String status) {
        this.id = id;
        this.customerName = customerName;
        this.movieTitle = movieTitle;
        this.startTime = startTime;
        this.quantity = quantity;
        this.totalAmount = totalAmount;
        this.status = status;
    }

    public Long getId() { return id; }
    public String getCustomerName() { return customerName; }
    public String getMovieTitle() { return movieTitle; }
    public String getStartTime() { return startTime; }
    public Integer getQuantity() { return quantity; }
    public Long getTotalAmount() { return totalAmount; }
    public String getStatus() { return status; }
}
