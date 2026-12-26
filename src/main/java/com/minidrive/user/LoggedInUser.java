package com.minidrive.user;

import java.util.List;

import org.springframework.security.core.userdetails.User;

/** Spring's own User class, plus the id from our users table. */
public class LoggedInUser extends User {

    private final long id;

    public LoggedInUser(long id, String email, String passwordHash) {
        super(email, passwordHash, List.of());
        this.id = id;
    }

    public long getId() {
        return id;
    }

    public String getEmail() {
        return getUsername();
    }
}
