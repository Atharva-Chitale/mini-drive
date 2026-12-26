package com.minidrive.user;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.minidrive.ApiException;
import com.minidrive.limit.NewAccountLimit;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class UserController {

    // BCrypt cannot take a password longer than 72 bytes.
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final NewAccountLimit newAccountLimit;

    public UserController(UserRepository users, PasswordEncoder passwordEncoder,
                          NewAccountLimit newAccountLimit) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.newAccountLimit = newAccountLimit;
    }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public void signup(@Valid @RequestBody SignupRequest request, HttpServletRequest httpRequest) {
        newAccountLimit.check(httpRequest);
        int passwordBytes = request.password().getBytes(StandardCharsets.UTF_8).length;
        if (passwordBytes > MAX_PASSWORD_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password is too long");
        }

        String email = request.email().toLowerCase(Locale.ROOT);
        String passwordHash = passwordEncoder.encode(request.password());
        try {
            users.create(email, passwordHash);
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN");
        }
    }

    /** Makes a temporary account. The page then logs in with it, like with any other account. */
    @PostMapping("/demo")
    @ResponseStatus(HttpStatus.CREATED)
    public DemoAccount demo(HttpServletRequest httpRequest) {
        newAccountLimit.check(httpRequest);
        String email = "demo-" + UUID.randomUUID().toString().substring(0, 13) + "@demo.invalid";
        String password = UUID.randomUUID().toString();
        users.createDemo(email, passwordEncoder.encode(password));
        return new DemoAccount(email, password);
    }

    @GetMapping("/me")
    public Map<String, String> me(@AuthenticationPrincipal LoggedInUser user) {
        return Map.of("email", user.getEmail());
    }

    @GetMapping("/csrf")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void csrf(CsrfToken token) {
        // Reading the token makes Spring send the XSRF-TOKEN cookie.
        token.getToken();
    }
}
