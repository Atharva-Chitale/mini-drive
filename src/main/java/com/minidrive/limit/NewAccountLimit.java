package com.minidrive.limit;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import com.minidrive.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** One visitor can make only a few accounts in an hour. */
@Component
public class NewAccountLimit {

    private static final int MAX_PER_HOUR = 10;

    private final Map<String, Integer> countByAddress = new HashMap<>();
    private Instant hourStart = Instant.now();

    // synchronized: only one request at a time may change the map
    public synchronized void check(HttpServletRequest request) {
        if (Duration.between(hourStart, Instant.now()).toHours() >= 1) {
            countByAddress.clear();
            hourStart = Instant.now();
        }
        int count = countByAddress.merge(addressOf(request), 1, Integer::sum);
        if (count > MAX_PER_HOUR) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ACCOUNTS");
        }
    }

    // Online, getRemoteAddr() gives Cloudflare's address. Cloudflare puts the real one in this header.
    private String addressOf(HttpServletRequest request) {
        String cloudflareAddress = request.getHeader("CF-Connecting-IP");
        if (cloudflareAddress != null) {
            return cloudflareAddress;
        }
        return request.getRemoteAddr();
    }
}
