package com.minidrive.user;

import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {

    private final JdbcClient jdbc;

    public UserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void create(String email, String passwordHash) {
        create(email, passwordHash, false);
    }

    public void createDemo(String email, String passwordHash) {
        create(email, passwordHash, true);
    }

    private void create(String email, String passwordHash, boolean isDemo) {
        jdbc.sql("""
                INSERT INTO users (email, password_hash, is_demo)
                VALUES (:email, :passwordHash, :isDemo)
                """)
                .param("email", email)
                .param("passwordHash", passwordHash)
                .param("isDemo", isDemo)
                .update();
    }

    public Optional<LoggedInUser> findByEmail(String email) {
        return jdbc.sql("SELECT id, email, password_hash FROM users WHERE email = :email")
                .param("email", email)
                .query((row, rowNumber) -> new LoggedInUser(
                        row.getLong("id"),
                        row.getString("email"),
                        row.getString("password_hash")))
                .optional();
    }
}
