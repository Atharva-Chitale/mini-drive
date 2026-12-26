package com.minidrive.limit;

import com.minidrive.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Render allows 5 GB of outgoing data a month, so the whole site has a limit for each day.
 * The count is in the database, because memory is lost when the server sleeps.
 */
@Component
public class TrafficLimit {

    private final JdbcClient jdbc;
    private final long dailyBytes;

    public TrafficLimit(JdbcClient jdbc, @Value("${limits.daily-mb}") long dailyMb) {
        this.jdbc = jdbc;
        this.dailyBytes = dailyMb * 1024 * 1024;
    }

    /** Call this before sending bytes to storage or to a visitor. */
    public void add(long bytes) {
        // One statement checks and adds, so two requests cannot both take the last free bytes.
        int rows = jdbc.sql("""
                INSERT INTO daily_traffic AS t (day, sent_bytes)
                SELECT CURRENT_DATE, :bytes WHERE :bytes <= :dailyBytes
                ON CONFLICT (day) DO UPDATE SET sent_bytes = t.sent_bytes + :bytes
                WHERE t.sent_bytes + :bytes <= :dailyBytes
                """)
                .param("bytes", bytes)
                .param("dailyBytes", dailyBytes)
                .update();
        if (rows == 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DAILY_LIMIT");
        }
    }
}
