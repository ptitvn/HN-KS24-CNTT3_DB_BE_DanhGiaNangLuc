-- I1. Phim chính kịch, hài dài từ 100 phút (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;
SELECT title , genre, duration_min
FROM movies
WHERE (genre = 'DRAMA' OR genre = 'COMEDY') AND dueation_min >= 100
ORDER BY release_date DESC, title ASC;
