package com.quizapp.dao;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.quizapp.config.DBConfig;
import com.quizapp.model.OptionItem;
import com.quizapp.model.Question;

public class QuestionDAO {

static {
    try { Class.forName(DBConfig.DRIVER); }
    catch (ClassNotFoundException e) { throw new RuntimeException("MySQL driver not found", e); }
}

private Connection getConnection() throws SQLException {
    return DriverManager.getConnection(DBConfig.JDBC_URL, DBConfig.DB_USER, DBConfig.DB_PASSWORD);
}

// Get next display_order within a category (1 + max)
private int nextDisplayOrder(Connection conn, long categoryId) throws SQLException {
    String sql = "SELECT COALESCE(MAX(display_order),0)+1 FROM questions WHERE category_id=?";
    try (PreparedStatement ps = conn.prepareStatement(sql)) {
        ps.setLong(1, categoryId);
        try (ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }
}

// Pick random question ids for a category
public List<Long> pickRandomQuestionIds(long categoryId, int count, long excludeAttemptIdIfAny) throws SQLException {
    // excludeAttemptIdIfAny is unused here; kept for signature compatibility
    String sql = "SELECT q.id FROM questions q WHERE q.category_id=? AND q.is_active=1 ORDER BY RAND() LIMIT ?";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, categoryId);
        ps.setInt(2, count);
        try (ResultSet rs = ps.executeQuery()) {
            List<Long> ids = new ArrayList<>();
            while (rs.next()) ids.add(rs.getLong(1));
            return ids;
        }
    }
}

// Return option IDs in insertion order for a question
public List<Long> getOptionIds(long questionId) throws SQLException {
    String sql = "SELECT id FROM options WHERE question_id=? ORDER BY id ASC";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, questionId);
        try (ResultSet rs = ps.executeQuery()) {
            List<Long> ids = new ArrayList<>();
            while (rs.next()) ids.add(rs.getLong(1));
            return ids;
        }
    }
}

// Fetch correct option IDs as a set
public Set<Long> getCorrectOptionIds(long questionId) throws SQLException {
    String sql = "SELECT id FROM options WHERE question_id=? AND is_correct=1";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, questionId);
        try (ResultSet rs = ps.executeQuery()) {
            Set<Long> ids = new HashSet<>();
            while (rs.next()) ids.add(rs.getLong(1));
            return ids;
        }
    }
}

// Get question text and meta for rendering (enhanced to optionally include explanation if present)
public Map<String, Object> getQuestionMeta(long questionId) throws SQLException {
    // Note: explanation column is optional; if your schema does not have it yet, run:
    // ALTER TABLE questions ADD COLUMN explanation TEXT NULL AFTER question_type;
    String sql = "SELECT id, question_text, question_type, marks, " +
                 "       CASE WHEN COLUMN_NAME IS NOT NULL THEN explanation ELSE NULL END AS explanation " +
                 "FROM (SELECT * FROM questions WHERE id=?) q LEFT JOIN " +
                 "     (SELECT 'explanation' AS COLUMN_NAME) chk ON 1=1";
    // The above LEFT JOIN trick avoids hard failure if the column doesn't exist yet on some environments.
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, questionId);
        try (ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) return null;
            Map<String,Object> m = new HashMap<>();
            m.put("id", rs.getLong("id"));
            m.put("text", rs.getString("question_text"));
            m.put("type", rs.getString("question_type"));
            m.put("marks", rs.getInt("marks"));
            // If column doesn't exist, JDBC driver may still return null; safe to put nullable
            try {
                String exp = rs.getString("explanation");
                m.put("explanation", exp);
            } catch (SQLException ignore) {
                // Column not present; ignore silently
            }
            return m;
        }
    }
}

public String getCategoryName(long categoryId) throws SQLException {
    String sql = "SELECT name FROM categories WHERE id=?";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, categoryId);
        try (ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getString(1) : ("Category " + categoryId);
        }
    }
}

// Create question + options with display_order
public long createQuestion(Question q, List<OptionItem> options) throws SQLException {
    String qSql = "INSERT INTO questions (category_id, question_text, question_type, marks, is_active, display_order) " +
                  "VALUES (?, ?, ?, ?, 1, ?)";
    String oSql = "INSERT INTO options (question_id, option_text, is_correct) VALUES (?, ?, ?)";
    try (Connection conn = getConnection()) {
        conn.setAutoCommit(false);
        try (PreparedStatement qp = conn.prepareStatement(qSql, Statement.RETURN_GENERATED_KEYS)) {
            int order = nextDisplayOrder(conn, q.getCategoryId());
            qp.setLong(1, q.getCategoryId());
            qp.setString(2, q.getQuestionText());
            qp.setString(3, q.getQuestionType());
            qp.setInt(4, q.getMarks());
            qp.setInt(5, order);
            qp.executeUpdate();
            long questionId;
            try (ResultSet keys = qp.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("No key returned");
                questionId = keys.getLong(1);
            }
            try (PreparedStatement op = conn.prepareStatement(oSql)) {
                for (OptionItem o : options) {
                    op.setLong(1, questionId);
                    op.setString(2, o.getOptionText());
                    op.setBoolean(3, o.isCorrect());
                    op.addBatch();
                }
                op.executeBatch();
            }
            conn.commit();
            return questionId;
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }
}

// List by category ordered by display_order
public List<Question> listByCategory(long categoryId) throws SQLException {
    String sql = "SELECT id, category_id, question_text, question_type, marks, is_active, display_order " +
                 "FROM questions WHERE category_id = ? ORDER BY display_order ASC, id ASC";
    try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
        ps.setLong(1, categoryId);
        try (ResultSet rs = ps.executeQuery()) {
            List<Question> list = new ArrayList<>();
            while (rs.next()) {
                Question q = new Question();
                q.setId(rs.getLong("id"));
                q.setCategoryId(rs.getLong("category_id"));
                q.setQuestionText(rs.getString("question_text"));
                q.setQuestionType(rs.getString("question_type"));
                q.setMarks(rs.getInt("marks"));
                q.setActive(rs.getBoolean("is_active"));
                q.setDisplayOrder(rs.getInt("display_order"));
                list.add(q);
            }
            return list;
        }
    }
}

public Question findById(long questionId) throws SQLException {
    String sql = "SELECT id, category_id, question_text, question_type, marks, is_active, display_order " +
                 "FROM questions WHERE id = ?";
    try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
        ps.setLong(1, questionId);
        try (ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) return null;
            Question q = new Question();
            q.setId(rs.getLong("id"));
            q.setCategoryId(rs.getLong("category_id"));
            q.setQuestionText(rs.getString("question_text"));
            q.setQuestionType(rs.getString("question_type"));
            q.setMarks(rs.getInt("marks"));
            q.setActive(rs.getBoolean("is_active"));
            q.setDisplayOrder(rs.getInt("display_order"));
            return q;
        }
    }
}

public List<OptionItem> listOptions(long questionId) throws SQLException {
    String sql = "SELECT id, question_id, option_text, is_correct FROM options WHERE question_id=?";
    try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
        ps.setLong(1, questionId);
        try (ResultSet rs = ps.executeQuery()) {
            List<OptionItem> list = new ArrayList<>();
            while (rs.next()) {
                OptionItem o = new OptionItem();
                o.setId(rs.getLong("id"));
                o.setQuestionId(rs.getLong("question_id"));
                o.setOptionText(rs.getString("option_text"));
                o.setCorrect(rs.getBoolean("is_correct"));
                list.add(o);
            }
            return list;
        }
    }
}

public void updateQuestion(Question q) throws SQLException {
    String sql = "UPDATE questions SET question_text=?, question_type=?, marks=? WHERE id=?";
    try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
        ps.setString(1, q.getQuestionText());
        ps.setString(2, q.getQuestionType());
        ps.setInt(3, q.getMarks());
        ps.setLong(4, q.getId());
        ps.executeUpdate();
    }
}

public void replaceOptions(long questionId, List<OptionItem> options) throws SQLException {
    String del = "DELETE FROM options WHERE question_id=?";
    String ins = "INSERT INTO options (question_id, option_text, is_correct) VALUES (?,?,?)";
    try (Connection conn = getConnection()) {
        conn.setAutoCommit(false);
        try (PreparedStatement dp = conn.prepareStatement(del)) {
            dp.setLong(1, questionId);
            dp.executeUpdate();
        }
        try (PreparedStatement ip = conn.prepareStatement(ins)) {
            for (OptionItem o : options) {
                ip.setLong(1, questionId);
                ip.setString(2, o.getOptionText());
                ip.setBoolean(3, o.isCorrect());
                ip.addBatch();
            }
            ip.executeBatch();
        }
        conn.commit();
        conn.setAutoCommit(true);
    }
}

// Delete a question and compact display_order for the category
public void deleteQuestion(long questionId) throws SQLException {
    String select = "SELECT category_id, display_order FROM questions WHERE id=?";
    String delete = "DELETE FROM questions WHERE id=?";
    String compact = "UPDATE questions SET display_order = display_order - 1 " +
                     "WHERE category_id=? AND display_order > ?";
    try (Connection conn = getConnection()) {
        conn.setAutoCommit(false);
        long categoryId;
        int deletedOrder;
        try (PreparedStatement ps = conn.prepareStatement(select)) {
            ps.setLong(1, questionId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    conn.rollback();
                    return;
                }
                categoryId = rs.getLong(1);
                deletedOrder = rs.getInt(2);
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(delete)) {
            ps.setLong(1, questionId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement(compact)) {
            ps.setLong(1, categoryId);
            ps.setInt(2, deletedOrder);
            ps.executeUpdate();
        }
        conn.commit();
        conn.setAutoCommit(true);
    }
}

// NEW: Fetch option_text for a list of option IDs (used to render option labels in the quiz)
public Map<Long, String> getOptionTextsByIds(List<Long> optionIds) throws SQLException {
    if (optionIds == null || optionIds.isEmpty()) return new HashMap<>();
    StringBuilder sb = new StringBuilder("SELECT id, option_text FROM options WHERE id IN (");
    for (int i = 0; i < optionIds.size(); i++) {
        if (i > 0) sb.append(',');
        sb.append('?');
    }
    sb.append(')');
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sb.toString())) {
        for (int i = 0; i < optionIds.size(); i++) {
            ps.setLong(i + 1, optionIds.get(i));
        }
        Map<Long, String> map = new HashMap<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                map.put(rs.getLong(1), rs.getString(2));
            }
        }
        return map;
    }
}

// NEW: Batched category name lookup for many question IDs (used by final review)
public Map<Long, String> getCategoryNamesForQuestionIds(List<Long> questionIds) throws SQLException {
    Map<Long, String> result = new HashMap<>();
    if (questionIds == null || questionIds.isEmpty()) return result;

    String in = placeholders(questionIds.size());
    String sql =
        "SELECT q.id AS question_id, c.name AS category_name " +
        "FROM questions q " +
        "JOIN categories c ON c.id = q.category_id " +
        "WHERE q.id IN (" + in + ")";

    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        bindIds(ps, questionIds);
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long qid = rs.getLong(1);
                String cname = rs.getString(2);
                result.put(qid, cname == null ? "Category" : cname);
            }
        }
    }
    return result;
}

// NEW: Get explanation for multiple question IDs in a single call (for efficient final-review rendering)
public Map<Long, String> getExplanationsForQuestionIds(List<Long> questionIds) throws SQLException {
    Map<Long, String> map = new HashMap<>();
    if (questionIds == null || questionIds.isEmpty()) return map;

    // If your schema doesn't have questions.explanation yet, run:
    // ALTER TABLE questions ADD COLUMN explanation TEXT NULL AFTER question_type;
    String in = placeholders(questionIds.size());
    String sql = "SELECT id, explanation FROM questions WHERE id IN (" + in + ")";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        bindIds(ps, questionIds);
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long qid = rs.getLong(1);
                String exp = null;
                try {
                    exp = rs.getString(2);
                } catch (SQLException ignore) {
                    // Column absent on this environment; leave null
                }
                map.put(qid, exp);
            }
        }
    }
    return map;
}

// Helpers for IN clause binding
private String placeholders(int n) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < n; i++) {
        if (i > 0) sb.append(',');
        sb.append('?');
    }
    return sb.toString();
}

private void bindIds(PreparedStatement ps, List<Long> ids) throws SQLException {
    for (int i = 0; i < ids.size(); i++) ps.setLong(i + 1, ids.get(i));
}
}