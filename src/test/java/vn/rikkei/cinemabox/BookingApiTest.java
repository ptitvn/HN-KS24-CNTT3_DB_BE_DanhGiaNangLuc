package vn.rikkei.cinemabox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import vn.rikkei.cinemabox.booking.Booking;
import vn.rikkei.cinemabox.booking.BookingRepository;
import vn.rikkei.cinemabox.movie.MovieRepository;
import vn.rikkei.cinemabox.showtime.RoomRepository;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@SpringBootTest
@AutoConfigureMockMvc
class BookingApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ShowtimeRepository showtimeRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private RoomRepository roomRepository;

    private Showtime createShowtime(long price, int availableSeats) {
        Showtime showtime = new Showtime();
        showtime.setMovie(movieRepository.findById(1L).orElseThrow());
        showtime.setRoom(roomRepository.findById(1L).orElseThrow());
        showtime.setStartTime(LocalDateTime.of(2026, 12, 20, 19, 30));
        showtime.setPrice(price);
        showtime.setAvailableSeats(availableSeats);
        return showtimeRepository.save(showtime);
    }

    @Test
    void datVeThanhCongChoKhachStandardVaGoldGiam15PhanTramLamTronXuong() throws Exception {
        Showtime showtime = createShowtime(100_001L, 10);

        // Khách STANDARD (id=2): 2 * 100_001 = 200_002
        String stdBody = """
                { "customerId": 2, "showtimeId": %d, "quantity": 2 }
                """.formatted(showtime.getId());
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(stdBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value(2))
                .andExpect(jsonPath("$.showtimeId").value(showtime.getId()))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.totalAmount").value(200_002L))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").isNotEmpty());

        // Khách GOLD (id=1): 1 * 100_001 * 0.85 = 85_000.85 -> làm tròn xuống 85_000
        String goldBody = """
                { "customerId": 1, "showtimeId": %d, "quantity": 1 }
                """.formatted(showtime.getId());
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(goldBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(85_000L))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        Showtime updated = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertThat(updated.getAvailableSeats()).isEqualTo(7);
    }

    @Test
    void loiValidationKhiThieuTruongHoacQuantityNgoaiKhoang() throws Exception {
        String invalidBody = """
                { "customerId": null, "showtimeId": 1, "quantity": 9 }
                """;
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details").isNotEmpty());
    }

    @Test
    void loi404KhiKhachHoacSuatChieuKhongTonTai() throws Exception {
        String missingCustomer = """
                { "customerId": 999999, "showtimeId": 1, "quantity": 1 }
                """;
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(missingCustomer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        String missingShowtime = """
                { "customerId": 2, "showtimeId": 999999, "quantity": 1 }
                """;
        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(missingShowtime))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void loi409KhiKhongDuGheVaKhongThayDoiDuLieu() throws Exception {
        Showtime showtime = createShowtime(100_000L, 2);
        String body = """
                { "customerId": 2, "showtimeId": %d, "quantity": 3 }
                """.formatted(showtime.getId());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));

        assertThat(showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats()).isEqualTo(2);
        assertThat(bookingRepository.findByShowtimeId(showtime.getId())).isEmpty();
    }

    @Test
    void thanhToanBiTuChoiHoanTacGheVaKhongTaoVeConfirmed() throws Exception {
        Showtime showtime = createShowtime(300_000L, 10);
        // 4 * 300_000 = 1_200_000 > 1_000_000 -> FakePaymentGateway từ chối
        String body = """
                { "customerId": 2, "showtimeId": %d, "quantity": 4 }
                """.formatted(showtime.getId());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));

        Showtime after = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertThat(after.getAvailableSeats()).isEqualTo(10);
        assertThat(bookingRepository.findByShowtimeId(showtime.getId())).isEmpty();
    }

    @Test
    void huyVeThanhCongHoanGheVaChanHuyLai() throws Exception {
        Showtime showtime = createShowtime(100_000L, 10);
        String body = """
                { "customerId": 2, "showtimeId": %d, "quantity": 3 }
                """.formatted(showtime.getId());

        MvcResult createResult = mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode createdJson = objectMapper.readTree(createResult.getResponse().getContentAsString());
        long bookingId = createdJson.get("id").asLong();
        assertThat(showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats()).isEqualTo(7);

        mvc.perform(post("/api/bookings/{id}/cancel", bookingId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(bookingId))
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertThat(showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats()).isEqualTo(10);

        mvc.perform(post("/api/bookings/{id}/cancel", bookingId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_STATE"));

        mvc.perform(post("/api/bookings/999999/cancel"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void datVeDongThoiKhongBanVuotGhe() throws Exception {
        int initialSeats = 10;
        Showtime showtime = createShowtime(100_000L, initialSeats);
        int threads = 15;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        String body = """
                { "customerId": 2, "showtimeId": %d, "quantity": 2 }
                """.formatted(showtime.getId());

        for (int i = 0; i < threads; i++) {
            Callable<Integer> task = () -> {
                ready.countDown();
                start.await();
                return mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            };
            futures.add(pool.submit(task));
        }

        ready.await();
        start.countDown();

        int successCount = 0;
        int conflictCount = 0;
        for (Future<Integer> f : futures) {
            int statusCode = f.get();
            if (statusCode == 201) {
                successCount++;
            } else if (statusCode == 409) {
                conflictCount++;
            }
        }
        pool.shutdown();

        assertThat(successCount).isEqualTo(5);
        assertThat(conflictCount).isEqualTo(10);

        Showtime updated = showtimeRepository.findById(showtime.getId()).orElseThrow();
        List<Booking> bookings = bookingRepository.findByShowtimeId(showtime.getId());
        int confirmedSeats = bookings.stream()
                .filter(b -> "CONFIRMED".equals(b.getStatus()))
                .mapToInt(Booking::getQuantity)
                .sum();

        assertThat(updated.getAvailableSeats()).isEqualTo(0);
        assertThat(updated.getAvailableSeats() + confirmedSeats).isEqualTo(initialSeats);
        assertThat(bookings).allMatch(b -> "CONFIRMED".equals(b.getStatus()) && b.getPaymentRef() != null);
    }

    @Test
    void datVeDongThoiLanThanhToanLoiVanDungMaVaDuLieu() throws Exception {
        int initialSeats = 10;
        Showtime showtime = createShowtime(300_000L, initialSeats);
        int validRequests = 6;   // mỗi request 2 vé = 600_000 (hợp lệ)
        int failedRequests = 4;  // mỗi request 4 vé = 1_200_000 (vượt hạn mức -> 402)
        int totalThreads = validRequests + failedRequests;

        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        String validBody = """
                { "customerId": 2, "showtimeId": %d, "quantity": 2 }
                """.formatted(showtime.getId());
        String overLimitBody = """
                { "customerId": 2, "showtimeId": %d, "quantity": 4 }
                """.formatted(showtime.getId());

        for (int i = 0; i < totalThreads; i++) {
            String payload = (i < validRequests) ? validBody : overLimitBody;
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return mvc.perform(post("/api/bookings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payload))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            }));
        }

        ready.await();
        start.countDown();

        int count201 = 0;
        int count402 = 0;
        int count409 = 0;
        for (Future<Integer> f : futures) {
            int code = f.get();
            if (code == 201) {
                count201++;
            } else if (code == 402) {
                count402++;
            } else if (code == 409) {
                count409++;
            }
        }
        pool.shutdown();

        assertThat(count201 + count402 + count409).isEqualTo(totalThreads);
        assertThat(count201).isEqualTo(5);

        Showtime updated = showtimeRepository.findById(showtime.getId()).orElseThrow();
        List<Booking> bookings = bookingRepository.findByShowtimeId(showtime.getId());
        int confirmedSeats = bookings.stream()
                .filter(b -> "CONFIRMED".equals(b.getStatus()))
                .mapToInt(Booking::getQuantity)
                .sum();

        assertThat(updated.getAvailableSeats()).isEqualTo(0);
        assertThat(updated.getAvailableSeats() + confirmedSeats).isEqualTo(initialSeats);
        assertThat(bookings).allMatch(b -> "CONFIRMED".equals(b.getStatus()) && b.getPaymentRef() != null);
    }
}
