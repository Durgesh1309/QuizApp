package com.quizapp.dao;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import com.quizapp.config.DBConfig;
import com.quizapp.model.Category;
public class CategoryDAO {


static {
    try { Class.forName(DBConfig.DRIVER); }
    catch (ClassNotFoundException e) { throw new RuntimeException(e); }
}

private Connection getConnection() throws SQLException {
    return DriverManager.getConnection(DBConfig.JDBC_URL, DBConfig.DB_USER, DBConfig.DB_PASSWORD);
}

public boolean create(String name) throws SQLException {
    String sql = "INSERT INTO categories (name, is_active) VALUES (?, 1)";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setString(1, name);
        return ps.executeUpdate() > 0;
    }
}

public List<Category> listActive() throws SQLException {
    String sql = "SELECT id, name, is_active FROM categories WHERE is_active=1 ORDER BY name";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        try (ResultSet rs = ps.executeQuery()) {
            List<Category> out = new ArrayList<>();
            while (rs.next()) {
                Category cat = new Category();
                cat.setId(rs.getLong("id"));
                cat.setName(rs.getString("name"));
                cat.setActive(rs.getBoolean("is_active"));
                out.add(cat);
            }
            return out;
        }
    }
}

public List<Category> listActiveInSequence() throws SQLException {
    String sql = "SELECT id, name, is_active FROM categories WHERE is_active=1 ORDER BY id ASC";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        try (ResultSet rs = ps.executeQuery()) {
            List<Category> out = new ArrayList<>();
            while (rs.next()) {
                Category cat = new Category();
                cat.setId(rs.getLong("id"));
                cat.setName(rs.getString("name"));
                cat.setActive(rs.getBoolean("is_active"));
                out.add(cat);
            }
            return out;
        }
    }
}

public Long findFirstActiveCategoryId() throws SQLException {
    String sql = "SELECT id FROM categories WHERE is_active=1 ORDER BY id ASC LIMIT 1";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        try (ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : null;
        }
    }
}

public List<Category> listAll() throws SQLException {
    String sql = "SELECT id, name, is_active FROM categories ORDER BY name";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        try (ResultSet rs = ps.executeQuery()) {
            List<Category> out = new ArrayList<>();
            while (rs.next()) {
                Category cat = new Category();
                cat.setId(rs.getLong("id"));
                cat.setName(rs.getString("name"));
                cat.setActive(rs.getBoolean("is_active"));
                out.add(cat);
            }
            return out;
        }
    }
}

public boolean toggleActive(long id, boolean active) throws SQLException {
    String sql = "UPDATE categories SET is_active=? WHERE id=?";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setBoolean(1, active);
        ps.setLong(2, id);
        return ps.executeUpdate() > 0;
    }
}

public boolean rename(long id, String newName) throws SQLException {
    String sql = "UPDATE categories SET name=? WHERE id=?";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setString(1, newName);
        ps.setLong(2, id);
        return ps.executeUpdate() > 0;
    }
}

public String findNameById(long id) throws SQLException {
    String sql = "SELECT name FROM categories WHERE id=?";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, id);
        try (ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getString(1) : null;
        }
    }
}
}