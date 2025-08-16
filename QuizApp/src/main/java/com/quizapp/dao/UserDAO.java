package com.quizapp.dao;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;

import com.quizapp.config.DBConfig;
import com.quizapp.model.User;
public class UserDAO {


static {
    try { Class.forName(DBConfig.DRIVER); }
    catch (ClassNotFoundException e) { throw new RuntimeException(e); }
}

private Connection getConnection() throws SQLException {
    return DriverManager.getConnection(DBConfig.JDBC_URL, DBConfig.DB_USER, DBConfig.DB_PASSWORD);
}

public boolean emailExists(String email) throws SQLException {
    String sql = "SELECT 1 FROM users WHERE email=?";
    try (Connection conn = getConnection();
         PreparedStatement ps = conn.prepareStatement(sql)) {
        ps.setString(1, email);
        try (ResultSet rs = ps.executeQuery()) {
            return rs.next();
        }
    }
}

public boolean insertUser(User u) throws SQLException {
    String sql = "INSERT INTO users (name, email, role, password) VALUES (?, ?, ?, ?)";
    try (Connection conn = getConnection();
         PreparedStatement ps = conn.prepareStatement(sql)) {
        ps.setString(1, u.getName());
        ps.setString(2, u.getEmail());
        ps.setString(3, u.getRole());
        ps.setString(4, u.getPassword());
        return ps.executeUpdate() > 0;
    }
}

public User findByEmailRolePassword(String email, String role, String password) throws SQLException {
    String sql = "SELECT id, name, email, role, password FROM users WHERE email=? AND role=? AND password=?";
    try (Connection conn = getConnection();
         PreparedStatement ps = conn.prepareStatement(sql)) {
        ps.setString(1, email);
        ps.setString(2, role);
        ps.setString(3, password);
        try (ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) return null;
            User u = new User();
            u.setId(rs.getLong("id"));
            u.setName(rs.getString("name"));
            u.setEmail(rs.getString("email"));
            u.setRole(rs.getString("role"));
            u.setPassword(rs.getString("password"));
            return u;
        }
    }
}

public Set<Long> categoriesCompleted(long userId) throws SQLException {
    String sql =
        "SELECT DISTINCT q.category_id " +
        "FROM attempts a " +
        "JOIN attempt_questions aq ON aq.attempt_id = a.id " +
        "JOIN questions q ON q.id = aq.question_id " +
        "WHERE a.user_id = ? AND a.status = 'completed'";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, userId);
        try (ResultSet rs = ps.executeQuery()) {
            Set<Long> out = new HashSet<>();
            while (rs.next()) out.add(rs.getLong(1));
            return out;
        }
    }
}

public boolean hasOngoingAttempt(long userId, long categoryId) throws SQLException {
    String sql =
        "SELECT 1 " +
        "FROM attempts a " +
        "JOIN attempt_questions aq ON aq.attempt_id = a.id " +
        "JOIN questions q ON q.id = aq.question_id " +
        "WHERE a.user_id = ? AND a.status = 'started' AND q.category_id = ? " +
        "LIMIT 1";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, userId);
        ps.setLong(2, categoryId);
        try (ResultSet rs = ps.executeQuery()) {
            return rs.next();
        }
    }
}
}