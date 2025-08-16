package com.quizapp.dao;

import com.quizapp.config.DBConfig;
import com.quizapp.model.Attempt;
import com.quizapp.model.AttemptDetail;

import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class AttemptDAO {

static {
    try { Class.forName(DBConfig.DRIVER); } catch (ClassNotFoundException e) { throw new RuntimeException(e); }
}

private Connection getConnection() throws SQLException {
    return DriverManager.getConnection(DBConfig.JDBC_URL, DBConfig.DB_USER, DBConfig.DB_PASSWORD);
}

// ========== User quiz flow methods (existing) ==========

public long createAttempt(long userId, int total, int durationSeconds) throws SQLException {
    String sql = "INSERT INTO attempts (user_id, started_at, score, total, percent, duration_seconds, status) " +
                 "VALUES (?, NOW(), 0, ?, 0.00, ?, 'started')";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
        ps.setLong(1, userId);
        ps.setInt(2, total);
        ps.setInt(3, durationSeconds);
        ps.executeUpdate();
        try (ResultSet rs = ps.getGeneratedKeys()) {
            if (!rs.next()) throw new SQLException("No key for attempt");
            return rs.getLong(1);
        }
    }
}

public void mapAttemptQuestions(long attemptId, List<Long> questionIds, List<String> optionOrders) throws SQLException {
    String sql = "INSERT INTO attempt_questions (attempt_id, question_id, ord, option_order) VALUES (?,?,?,?)";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        for (int i = 0; i < questionIds.size(); i++) {
            ps.setLong(1, attemptId);
            ps.setLong(2, questionIds.get(i));
            ps.setInt(3, i + 1);
            ps.setString(4, optionOrders.get(i));
            ps.addBatch();
        }
        ps.executeBatch();
    }
}

public AttemptMeta loadAttemptMeta(long attemptId) throws SQLException {
    String sql = "SELECT a.user_id, a.started_at, a.completed_at, a.duration_seconds, a.status, a.total " +
                 "FROM attempts a WHERE a.id=?";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, attemptId);
        try (ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) return null;
            AttemptMeta m = new AttemptMeta();
            m.userId = rs.getLong(1);
            Timestamp st = rs.getTimestamp(2);
            m.startedAt = st != null ? st.toLocalDateTime() : null;
            Timestamp ct = rs.getTimestamp(3);
            m.completedAt = (ct == null) ? null : ct.toLocalDateTime();
            m.durationSeconds = rs.getInt(4);
            m.status = rs.getString(5);
            m.total = rs.getInt(6);
            return m;
        }
    }
}

public static class AttemptMeta {
    public long userId;
    public LocalDateTime startedAt;
    public LocalDateTime completedAt;
    public int durationSeconds;
    public String status;
    public int total;
}

public AttemptQuestion fetchAttemptQuestion(long attemptId, int ord) throws SQLException {
    String sql = "SELECT question_id, option_order FROM attempt_questions WHERE attempt_id=? AND ord=?";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, attemptId);
        ps.setInt(2, ord);
        try (ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) return null;
            AttemptQuestion aq = new AttemptQuestion();
            aq.questionId = rs.getLong(1);
            aq.optionOrder = rs.getString(2);
            return aq;
        }
    }
}

public static class AttemptQuestion {
    public long questionId;
    public String optionOrder;
}

public Integer countAttemptQuestions(long attemptId) throws SQLException {
    String sql = "SELECT COUNT(*) FROM attempt_questions WHERE attempt_id=?";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, attemptId);
        try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getInt(1); }
    }
}

public void upsertAnswer(long attemptId, long questionId, String selectedCsv, boolean correct, int marksAwarded) throws SQLException {
    String sql = "INSERT INTO attempt_details (attempt_id, question_id, selected_option_ids, is_correct, marks_awarded) " +
                 "VALUES (?,?,?,?,?) " +
                 "ON DUPLICATE KEY UPDATE selected_option_ids=VALUES(selected_option_ids), is_correct=VALUES(is_correct), marks_awarded=VALUES(marks_awarded)";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, attemptId);
        ps.setLong(2, questionId);
        ps.setString(3, selectedCsv == null ? "" : selectedCsv);
        ps.setBoolean(4, correct);
        ps.setInt(5, marksAwarded);
        ps.executeUpdate();
    }
}

public void finalizeAttempt(long attemptId) throws SQLException {
    String agg = "SELECT COALESCE(SUM(marks_awarded),0) FROM attempt_details WHERE attempt_id=?";
    String upd = "UPDATE attempts SET score=?, percent=CASE WHEN total>0 THEN (?/total)*100 ELSE 0 END, completed_at=NOW(), status='completed' WHERE id=?";
    try (Connection c = getConnection()) {
        int score = 0;
        try (PreparedStatement ps = c.prepareStatement(agg)) {
            ps.setLong(1, attemptId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) score = rs.getInt(1);
            }
        }
        try (PreparedStatement ps = c.prepareStatement(upd)) {
            ps.setInt(1, score);
            ps.setDouble(2, score);
            ps.setLong(3, attemptId);
            ps.executeUpdate();
        }
    }
}

public Long getLatestOngoingAttemptId(long userId) throws SQLException {
    String sql = "SELECT id FROM attempts WHERE user_id=? AND status='started' ORDER BY started_at DESC, id DESC LIMIT 1";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, userId);
        try (ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : null;
        }
    }
}

// ========== Admin-style aggregate listings (existing) ==========

public int countAttempts(Long userId, String status, LocalDate from, LocalDate to) throws SQLException {
    StringBuilder sb = new StringBuilder("SELECT COUNT(*) FROM attempts a WHERE 1=1 ");
    List<Object> params = new ArrayList<>();

    if (userId != null) { sb.append("AND a.user_id=? "); params.add(userId); }
    if (status != null && !status.isEmpty()) { sb.append("AND a.status=? "); params.add(status); }
    if (from != null) { sb.append("AND DATE(a.started_at) >= ? "); params.add(Date.valueOf(from)); }
    if (to != null) { sb.append("AND DATE(a.started_at) <= ? "); params.add(Date.valueOf(to)); }

    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sb.toString())) {
        bind(ps, params);
        try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getInt(1); }
    }
}

public List<Attempt> listAttempts(Long userId, String status, LocalDate from, LocalDate to, int page, int size) throws SQLException {
    StringBuilder sb = new StringBuilder(
        "SELECT a.id, a.user_id, u.name, u.email, a.started_at, a.completed_at, " +
        "  (SELECT COUNT(*) FROM attempt_questions aq WHERE aq.attempt_id = a.id) AS total_questions, " +
        "  (SELECT COUNT(*) FROM attempt_details d WHERE d.attempt_id = a.id AND d.is_correct = 1) AS correct_count, " +
        "  a.duration_seconds, a.status " +
        "FROM attempts a JOIN users u ON u.id = a.user_id WHERE 1=1 ");
    List<Object> params = new ArrayList<>();

    if (userId != null) { sb.append("AND a.user_id=? "); params.add(userId); }
    if (status != null && !status.isEmpty()) { sb.append("AND a.status=? "); params.add(status); }
    if (from != null) { sb.append("AND DATE(a.started_at) >= ? "); params.add(Date.valueOf(from)); }
    if (to != null) { sb.append("AND DATE(a.started_at) <= ? "); params.add(Date.valueOf(to)); }

    sb.append("ORDER BY a.started_at DESC, a.id DESC LIMIT ? OFFSET ?");
    int offset = (page - 1) * size;
    params.add(size);
    params.add(offset);

    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sb.toString())) {
        bind(ps, params);
        try (ResultSet rs = ps.executeQuery()) {
            List<Attempt> list = new ArrayList<>();
            while (rs.next()) {
                Attempt a = new Attempt();
                a.setId(rs.getLong(1));
                a.setUserId(rs.getLong(2));
                a.setUserName(rs.getString(3));
                a.setUserEmail(rs.getString(4));
                Timestamp st = rs.getTimestamp(5);
                a.setStartedAt(st != null ? st.toLocalDateTime() : null);
                Timestamp ct = rs.getTimestamp(6);
                a.setCompletedAt(ct != null ? ct.toLocalDateTime() : null);

                int totalQ = rs.getInt(7);
                int correct = rs.getInt(8);
                a.setTotal(totalQ);
                a.setScore(correct);
                double percent = (totalQ > 0) ? (correct * 100.0 / totalQ) : 0.0;
                a.setPercent(percent);

                a.setDurationSeconds(rs.getInt(9));
                a.setStatus(rs.getString(10));
                list.add(a);
            }
            return list;
        }
    }
}

public Attempt getAttempt(Long attemptId) throws SQLException {
    String sql =
        "SELECT a.id, a.user_id, u.name, u.email, a.started_at, a.completed_at, " +
        "  (SELECT COUNT(*) FROM attempt_questions aq WHERE aq.attempt_id = a.id) AS total_questions, " +
        "  (SELECT COUNT(*) FROM attempt_details d WHERE d.attempt_id = a.id AND d.is_correct = 1) AS correct_count, " +
        "  a.duration_seconds, a.status " +
        "FROM attempts a JOIN users u ON u.id = a.user_id WHERE a.id = ?";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, attemptId);
        try (ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) return null;
            Attempt a = new Attempt();
            a.setId(rs.getLong(1));
            a.setUserId(rs.getLong(2));
            a.setUserName(rs.getString(3));
            a.setUserEmail(rs.getString(4));
            Timestamp st = rs.getTimestamp(5);
            a.setStartedAt(st != null ? st.toLocalDateTime() : null);
            Timestamp ct = rs.getTimestamp(6);
            a.setCompletedAt(ct != null ? ct.toLocalDateTime() : null);

            int totalQ = rs.getInt(7);
            int correct = rs.getInt(8);
            a.setTotal(totalQ);
            a.setScore(correct);
            double percent = (totalQ > 0) ? (correct * 100.0 / totalQ) : 0.0;
            a.setPercent(percent);

            a.setDurationSeconds(rs.getInt(9));
            a.setStatus(rs.getString(10));
            return a;
        }
    }
}
public List<CategorySummary> getUserCategoryLatestAttemptSummary(long userId) throws SQLException {
	// Build a derived table L that holds (category_id, max_completed_at) per user
	// Then join attempts a on completed_at=max_completed_at and compute correct/total for that attempt.
	String sql =
	"SELECT q.category_id, c.name, " +
	" COUNT(aq.question_id) AS total_q, " +
	" SUM(CASE WHEN d.is_correct=1 THEN 1 ELSE 0 END) AS correct_cnt " +
	"FROM ( " +
	" SELECT t.category_id, MAX(t.completed_at) AS max_completed_at " +
	" FROM ( " +
	" SELECT q2.category_id, a2.completed_at " +
	" FROM attempts a2 " +
	" JOIN attempt_questions aq2 ON aq2.attempt_id=a2.id " +
	" JOIN questions q2 ON q2.id=aq2.question_id " +
	" WHERE a2.user_id=? AND a2.status='completed' " +
	" ) t " +
	" GROUP BY t.category_id " +
	") L " +
	"JOIN attempts a ON a.user_id=? AND a.status='completed' AND a.completed_at=L.max_completed_at " +
	"JOIN attempt_questions aq ON aq.attempt_id=a.id " +
	"JOIN questions q ON q.id=aq.question_id AND q.category_id=L.category_id " +
	"LEFT JOIN attempt_details d ON d.attempt_id=a.id AND d.question_id=aq.question_id " +
	"JOIN categories c ON c.id=q.category_id " +
	"GROUP BY q.category_id, c.name " +
	"ORDER BY q.category_id ASC";


	try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
	    ps.setLong(1, userId);
	    ps.setLong(2, userId);
	    try (ResultSet rs = ps.executeQuery()) {
	        List<CategorySummary> list = new ArrayList<>();
	        while (rs.next()) {
	            CategorySummary cs = new CategorySummary();
	            cs.categoryId = rs.getLong(1);
	            cs.categoryName = rs.getString(2);
	            cs.totalQuestions = rs.getInt(3);
	            cs.correctCount = rs.getInt(4);
	            list.add(cs);
	        }
	        return list;
	    }
	}
	}
public List<AttemptDetail> getAttemptDetails(Long attemptId) throws SQLException {
    String sql =
        "SELECT q.question_text, d.selected_option_ids, d.is_correct, d.marks_awarded " +
        "FROM attempt_details d JOIN questions q ON q.id = d.question_id " +
        "WHERE d.attempt_id = ? ORDER BY q.id ASC";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, attemptId);
        try (ResultSet rs = ps.executeQuery()) {
            List<AttemptDetail> list = new ArrayList<>();
            while (rs.next()) {
                AttemptDetail d = new AttemptDetail();
                d.setQuestionText(rs.getString(1));
                d.setSelectedOptionIds(rs.getString(2));
                d.setCorrect(rs.getBoolean(3));
                d.setMarksAwarded(rs.getInt(4));
                list.add(d);
            }
            return list;
        }
    }
}

private void bind(PreparedStatement ps, List<Object> params) throws SQLException {
    for (int i = 0; i < params.size(); i++) {
        Object v = params.get(i);
        int idx = i + 1;
        if (v instanceof Long) ps.setLong(idx, (Long) v);
        else if (v instanceof Integer) ps.setInt(idx, (Integer) v);
        else if (v instanceof String) ps.setString(idx, (String) v);
        else if (v instanceof java.sql.Date) ps.setDate(idx, (java.sql.Date) v);
        else if (v == null) ps.setObject(idx, null);
        else ps.setObject(idx, v);
    }
}

private String placeholders(int n) {
    StringBuilder sb = new StringBuilder();
    for (int i=0;i<n;i++) { if (i>0) sb.append(','); sb.append('?'); }
    return sb.toString();
}

private void bindIds(PreparedStatement ps, List<Long> ids) throws SQLException {
    for (int i=0;i<ids.size();i++) ps.setLong(i+1, ids.get(i));
}

private List<Long> parseCsvIds(String csv) {
    List<Long> out = new ArrayList<>();
    if (csv == null || csv.trim().isEmpty()) return out;
    for (String s : csv.split(",")) {
        try { out.add(Long.parseLong(s.trim())); } catch (NumberFormatException ignore) {}
    }
    return out;
}

private void returnAdd(List<Attempt> list, Attempt a) {
    list.add(a);
}

// ========== Per-attempt user review (existing) ==========

public static class ReviewRow {
    public long questionId;
    public String questionText;
    public List<Option> options;
    public List<Long> selectedOptionIds;
    public List<Long> correctOptionIds;
    public boolean isCorrect;
    public Long categoryId;
}

public static class Option {
    public long id;
    public String text;
}

public List<ReviewRow> getUserReview(long attemptId) throws SQLException {
    String qSql = "SELECT ord, question_id FROM attempt_questions WHERE attempt_id=? ORDER BY ord ASC";
    List<Long> questionIds = new ArrayList<>();
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(qSql)) {
        ps.setLong(1, attemptId);
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) questionIds.add(rs.getLong(2));
        }
    }
    if (questionIds.isEmpty()) return new ArrayList<>();

    String inQ = placeholders(questionIds.size());
    String qTxtSql = "SELECT id, question_text FROM questions WHERE id IN (" + inQ + ")";
    java.util.Map<Long,String> qTextById = new java.util.HashMap<>();
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(qTxtSql)) {
        bindIds(ps, questionIds);
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) qTextById.put(rs.getLong(1), rs.getString(2));
        }
    }

    String optSql = "SELECT id, question_id, option_text FROM options WHERE question_id IN (" + inQ + ") ORDER BY id ASC";
    java.util.Map<Long,List<Option>> optionsByQ = new java.util.HashMap<>();
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(optSql)) {
        bindIds(ps, questionIds);
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long oid = rs.getLong(1);
                long qid = rs.getLong(2);
                String txt = rs.getString(3);
                Option o = new Option(); o.id = oid; o.text = txt;
                optionsByQ.computeIfAbsent(qid, k -> new ArrayList<>()).add(o);
            }
        }
    }

    String corrSql = "SELECT id, question_id FROM options WHERE is_correct=1 AND question_id IN (" + inQ + ")";
    java.util.Map<Long,List<Long>> correctByQ = new java.util.HashMap<>();
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(corrSql)) {
        bindIds(ps, questionIds);
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long oid = rs.getLong(1), qid = rs.getLong(2);
                correctByQ.computeIfAbsent(qid, k -> new ArrayList<>()).add(oid);
            }
        }
    }

    String selSql = "SELECT question_id, selected_option_ids, is_correct FROM attempt_details WHERE attempt_id=? AND question_id IN (" + inQ + ")";
    java.util.Map<Long,String> selectedCsvByQ = new java.util.HashMap<>();
    java.util.Map<Long,Boolean> correctFlagByQ = new java.util.HashMap<>();
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(selSql)) {
        ps.setLong(1, attemptId);
        int idx = 2;
        for (Long id : questionIds) ps.setLong(idx++, id);
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long qid = rs.getLong(1);
                selectedCsvByQ.put(qid, rs.getString(2) == null ? "" : rs.getString(2));
                correctFlagByQ.put(qid, rs.getBoolean(3));
            }
        }
    }

    List<ReviewRow> rows = new ArrayList<>();
    for (Long qid : questionIds) {
        ReviewRow row = new ReviewRow();
        row.questionId = qid;
        row.questionText = qTextById.getOrDefault(qid, "");
        row.options = optionsByQ.getOrDefault(qid, new ArrayList<>());
        row.correctOptionIds = correctByQ.getOrDefault(qid, new ArrayList<>());
        row.selectedOptionIds = parseCsvIds(selectedCsvByQ.getOrDefault(qid, ""));
        row.isCorrect = correctFlagByQ.getOrDefault(qid, Boolean.FALSE);
        rows.add(row);
    }
    return rows;
}

// ========== All-categories aggregation (existing) ==========

public boolean hasUnfinishedAttempt(long userId) throws SQLException {
    String sql = "SELECT 1 FROM attempts WHERE user_id=? AND status='started' LIMIT 1";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, userId);
        try (ResultSet rs = ps.executeQuery()) { return rs.next(); }
    }
}

public static class AllSummary {
    public int totalQuestions;
    public int correctCount;
    public double percent() { return totalQuestions > 0 ? (correctCount * 100.0 / totalQuestions) : 0.0; }
}

public AllSummary getUserAllAttemptsSummary(long userId) throws SQLException {
    String sql =
        "SELECT " +
        "  COALESCE((SELECT COUNT(*) FROM attempt_questions aq JOIN attempts a ON a.id=aq.attempt_id WHERE a.user_id=? AND a.status='completed'),0) AS total_q, " +
        "  COALESCE((SELECT COUNT(*) FROM attempt_details d JOIN attempts a ON a.id=d.attempt_id WHERE a.user_id=? AND a.status='completed' AND d.is_correct=1),0) AS correct_cnt";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, userId);
        ps.setLong(2, userId);
        try (ResultSet rs = ps.executeQuery()) {
            AllSummary s = new AllSummary();
            if (rs.next()) {
                s.totalQuestions = rs.getInt(1);
                s.correctCount = rs.getInt(2);
            }
            return s;
        }
    }
}

public static class CategorySummary {
    public long categoryId;
    public String categoryName;
    public int totalQuestions;
    public int correctCount;
}
public static class DistinctAllSummary {
public int distinctAttempted;
public int distinctEverCorrect;
public double percent() {
return distinctAttempted > 0 ? (distinctEverCorrect * 100.0 / distinctAttempted) : 0.0;
}
}

public DistinctAllSummary getUserAllAttemptsSummaryDistinct(long userId) throws SQLException {
String sql =
"SELECT " +
" COUNT(DISTINCT aq.question_id) AS distinct_attempted, " +
" COUNT(DISTINCT CASE WHEN d_any.is_correct = 1 THEN d_any.question_id END) AS distinct_ever_correct " +
"FROM attempts a " +
"JOIN attempt_questions aq ON aq.attempt_id = a.id " +
"LEFT JOIN ( " +
" SELECT d.question_id, 1 AS is_correct " +
" FROM attempt_details d " +
" JOIN attempts a2 ON a2.id = d.attempt_id " +
" WHERE a2.user_id=? AND a2.status='completed' AND d.is_correct=1 " +
" GROUP BY d.question_id " +
") d_any ON d_any.question_id = aq.question_id " +
"WHERE a.user_id=? AND a.status='completed'";
try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
ps.setLong(1, userId);
ps.setLong(2, userId);
try (ResultSet rs = ps.executeQuery()) {
DistinctAllSummary s = new DistinctAllSummary();
if (rs.next()) {
s.distinctAttempted = rs.getInt(1);
s.distinctEverCorrect = rs.getInt(2);
}
return s;
}
}
}

public List<CategorySummary> getUserCategorySummaries(long userId) throws SQLException {
    String sql =
        "SELECT q.category_id, c.name, " +
        "  COUNT(aq.question_id) AS total_q, " +
        "  SUM(CASE WHEN d.is_correct=1 THEN 1 ELSE 0 END) AS correct_cnt " +
        "FROM attempts a " +
        "JOIN attempt_questions aq ON aq.attempt_id = a.id " +
        "JOIN questions q ON q.id = aq.question_id " +
        "LEFT JOIN attempt_details d ON d.attempt_id = a.id AND d.question_id = aq.question_id " +
        "JOIN categories c ON c.id = q.category_id " +
        "WHERE a.user_id=? AND a.status='completed' " +
        "GROUP BY q.category_id, c.name " +
        "ORDER BY q.category_id ASC";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, userId);
        try (ResultSet rs = ps.executeQuery()) {
            List<CategorySummary> list = new ArrayList<>();
            while (rs.next()) {
                CategorySummary cs = new CategorySummary();
                cs.categoryId = rs.getLong(1);
                cs.categoryName = rs.getString(2);
                cs.totalQuestions = rs.getInt(3);
                cs.correctCount = rs.getInt(4);
                list.add(cs);
            }
            return list;
        }
    }
}

// Optional: distinct question-based category summaries
public List<CategorySummary> getUserCategorySummariesDistinct(long userId) throws SQLException {
String sql =
"SELECT q.category_id, c.name, " +
" COUNT(DISTINCT aq.question_id) AS distinct_attempted, " +
" COUNT(DISTINCT CASE WHEN d_any.is_correct = 1 THEN d_any.question_id END) AS distinct_ever_correct " +
"FROM attempts a " +
"JOIN attempt_questions aq ON aq.attempt_id = a.id " +
"JOIN questions q ON q.id = aq.question_id " +
"JOIN categories c ON c.id = q.category_id " +
"LEFT JOIN ( " +
" SELECT d.question_id, 1 AS is_correct " +
" FROM attempt_details d " +
" JOIN attempts a2 ON a2.id = d.attempt_id " +
" WHERE a2.user_id = ? AND a2.status='completed' AND d.is_correct = 1 " +
" GROUP BY d.question_id " +
") d_any ON d_any.question_id = aq.question_id " +
"WHERE a.user_id=? AND a.status='completed' " +
"GROUP BY q.category_id, c.name " +
"ORDER BY q.category_id ASC";
try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
ps.setLong(1, userId);
ps.setLong(2, userId);
try (ResultSet rs = ps.executeQuery()) {
List<CategorySummary> list = new ArrayList<>();
while (rs.next()) {
CategorySummary cs = new CategorySummary();
cs.categoryId = rs.getLong(1);
cs.categoryName = rs.getString(2);
cs.totalQuestions = rs.getInt(3); // distinct attempted
cs.correctCount = rs.getInt(4); // distinct ever-correct
list.add(cs);
}
return list;
}
}
}

public Map<Long, List<ReviewRow>> getUserAllReviewGrouped(long userId) throws SQLException {
    String qSql =
        "SELECT DISTINCT q.id AS question_id, q.category_id " +
        "FROM attempts a " +
        "JOIN attempt_questions aq ON aq.attempt_id = a.id " +
        "JOIN questions q ON q.id = aq.question_id " +
        "WHERE a.user_id=? AND a.status='completed' " +
        "ORDER BY q.category_id ASC, q.id ASC";
    List<Long> questionIds = new ArrayList<>();
    List<Long> categoryIds = new ArrayList<>();
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(qSql)) {
        ps.setLong(1, userId);
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                questionIds.add(rs.getLong(1));
                categoryIds.add(rs.getLong(2));
            }
        }
    }
    Map<Long, List<ReviewRow>> grouped = new LinkedHashMap<>();
    if (questionIds.isEmpty()) return grouped;

    String inQ = placeholders(questionIds.size());

    String qTxtSql = "SELECT id, question_text FROM questions WHERE id IN (" + inQ + ")";
    java.util.Map<Long,String> qTextById = new java.util.HashMap<>();
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(qTxtSql)) {
        bindIds(ps, questionIds);
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) qTextById.put(rs.getLong(1), rs.getString(2));
        }
    }

    String optSql = "SELECT id, question_id, option_text FROM options WHERE question_id IN (" + inQ + ") ORDER BY id ASC";
    java.util.Map<Long,List<Option>> optionsByQ = new java.util.HashMap<>();
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(optSql)) {
        bindIds(ps, questionIds);
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long oid = rs.getLong(1), qid = rs.getLong(2);
                String txt = rs.getString(3);
                Option o = new Option(); o.id = oid; o.text = txt;
                optionsByQ.computeIfAbsent(qid, k -> new ArrayList<>()).add(o);
            }
        }
    }

    String corrSql = "SELECT id, question_id FROM options WHERE is_correct=1 AND question_id IN (" + inQ + ")";
    java.util.Map<Long,List<Long>> correctByQ = new java.util.HashMap<>();
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(corrSql)) {
        bindIds(ps, questionIds);
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long oid = rs.getLong(1), qid = rs.getLong(2);
                correctByQ.computeIfAbsent(qid, k -> new ArrayList<>()).add(oid);
            }
        }
    }

    String selSql =
        "SELECT d.question_id, d.selected_option_ids, d.is_correct " +
        "FROM attempt_details d " +
        "JOIN attempts a ON a.id = d.attempt_id " +
        "WHERE a.user_id=? AND a.status='completed' AND d.question_id IN (" + inQ + ") " +
        "ORDER BY a.completed_at DESC";
    java.util.Map<Long,String> selectedCsvByQ = new java.util.HashMap<>();
    java.util.Map<Long,Boolean> correctFlagByQ = new java.util.HashMap<>();
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(selSql)) {
        ps.setLong(1, userId);
        int idx = 2;
        for (Long id : questionIds) ps.setLong(idx++, id);
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long qid = rs.getLong(1);
                if (!selectedCsvByQ.containsKey(qid)) {
                    selectedCsvByQ.put(qid, rs.getString(2) == null ? "" : rs.getString(2));
                    correctFlagByQ.put(qid, rs.getBoolean(3));
                }
            }
        }
    }

    for (int i = 0; i < questionIds.size(); i++) {
        long qid = questionIds.get(i);
        long cid = categoryIds.get(i);
        ReviewRow row = new ReviewRow();
        row.questionId = qid;
        row.categoryId = cid;
        row.questionText = qTextById.getOrDefault(qid, "");
        row.options = optionsByQ.getOrDefault(qid, new ArrayList<>());
        row.correctOptionIds = correctByQ.getOrDefault(qid, new ArrayList<>());
        row.selectedOptionIds = parseCsvIds(selectedCsvByQ.getOrDefault(qid, ""));
        row.isCorrect = correctFlagByQ.getOrDefault(qid, Boolean.FALSE);

        grouped.computeIfAbsent(cid, k -> new ArrayList<>()).add(row);
    }
    return grouped;
}

// ========== Retake + Past Scores helper methods (including history types) ==========

public Long getAttemptCategoryId(long attemptId) throws SQLException {
    String sql =
        "SELECT q.category_id " +
        "FROM attempt_questions aq " +
        "JOIN questions q ON q.id = aq.question_id " +
        "WHERE aq.attempt_id=? ORDER BY aq.ord ASC LIMIT 1";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, attemptId);
        try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getLong(1) : null; }
    }
}

// MISSING BEFORE: define the inner class used by history listings
public static class AttemptHistoryRow {
    public long attemptId;
    public LocalDateTime startedAt;
    public LocalDateTime completedAt;
    public String status;
    public int totalQuestions;
    public int correctCount;
    public double percent;
    public Long categoryId;     // nullable
    public String categoryName; // nullable
}

public List<AttemptHistoryRow> listUserAttempts(long userId, int page, int size) throws SQLException {
    int offset = Math.max(0, (page - 1) * size);
    String sql =
        "SELECT a.id, a.started_at, a.completed_at, a.status, " +
        "  (SELECT COUNT(*) FROM attempt_questions aq WHERE aq.attempt_id = a.id) AS total_q, " +
        "  (SELECT COUNT(*) FROM attempt_details d WHERE d.attempt_id = a.id AND d.is_correct = 1) AS correct_cnt, " +
        "  (SELECT q.category_id FROM attempt_questions aq2 JOIN questions q ON q.id=aq2.question_id WHERE aq2.attempt_id=a.id ORDER BY aq2.ord ASC LIMIT 1) AS cat_id, " +
        "  (SELECT c.name FROM categories c WHERE c.id = (SELECT q.category_id FROM attempt_questions aq3 JOIN questions q ON q.id=aq3.question_id WHERE aq3.attempt_id=a.id ORDER BY aq3.ord ASC LIMIT 1)) AS cat_name " +
        "FROM attempts a WHERE a.user_id=? ORDER BY a.started_at DESC, a.id DESC LIMIT ? OFFSET ?";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, userId);
        ps.setInt(2, size);
        ps.setInt(3, offset);
        try (ResultSet rs = ps.executeQuery()) {
            List<AttemptHistoryRow> list = new ArrayList<>();
            while (rs.next()) {
                AttemptHistoryRow r = new AttemptHistoryRow();
                r.attemptId = rs.getLong(1);
                Timestamp st = rs.getTimestamp(2);
                r.startedAt = st != null ? st.toLocalDateTime() : null;
                Timestamp ct = rs.getTimestamp(3);
                r.completedAt = ct != null ? ct.toLocalDateTime() : null;
                r.status = rs.getString(4);
                r.totalQuestions = rs.getInt(5);
                r.correctCount = rs.getInt(6);
                r.percent = (r.totalQuestions > 0) ? (r.correctCount * 100.0 / r.totalQuestions) : 0.0;
                long catId = rs.getLong(7);
                r.categoryId = rs.wasNull() ? null : catId;
                r.categoryName = rs.getString(8);
                list.add(r);
            }
            return list;
        }
    }
}

public static class LatestPerCategoryRow {
    public long categoryId;
    public String categoryName;
    public long attemptId;
    public LocalDateTime completedAt;
    public int totalQuestions;
    public int correctCount;
    public double percent;
}

public List<LatestPerCategoryRow> listUserAttemptsByCategory(long userId) throws SQLException {
    String sql =
        "SELECT t.category_id, c.name, t.attempt_id, t.completed_at, " +
        "  (SELECT COUNT(*) FROM attempt_questions aq WHERE aq.attempt_id = t.attempt_id) AS total_q, " +
        "  (SELECT COUNT(*) FROM attempt_details d WHERE d.attempt_id = t.attempt_id AND d.is_correct=1) AS correct_cnt " +
        "FROM ( " +
        "  SELECT DISTINCT q.category_id, a.id AS attempt_id, a.completed_at " +
        "  FROM attempts a " +
        "  JOIN attempt_questions aq ON aq.attempt_id=a.id " +
        "  JOIN questions q ON q.id=aq.question_id " +
        "  WHERE a.user_id=? AND a.status='completed' " +
        "  ORDER BY q.category_id ASC, a.completed_at DESC " +
        ") t JOIN categories c ON c.id = t.category_id " +
        "GROUP BY t.category_id, c.name, t.attempt_id, t.completed_at " +
        "ORDER BY t.category_id ASC, t.completed_at DESC";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, userId);
        try (ResultSet rs = ps.executeQuery()) {
            List<LatestPerCategoryRow> out = new ArrayList<>();
            while (rs.next()) {
                LatestPerCategoryRow r = new LatestPerCategoryRow();
                r.categoryId = rs.getLong(1);
                r.categoryName = rs.getString(2);
                r.attemptId = rs.getLong(3);
                Timestamp ct = rs.getTimestamp(4);
                r.completedAt = ct != null ? ct.toLocalDateTime() : null;
                r.totalQuestions = rs.getInt(5);
                r.correctCount = rs.getInt(6);
                r.percent = (r.totalQuestions > 0) ? (r.correctCount * 100.0 / r.totalQuestions) : 0.0;
                out.add(r);
            }
            return out;
        }
    }
}

// Wrong-only helpers (FIXED for MySQL compatibility)
public List<Long> listWrongQuestionIds(long userId) throws SQLException {
    String sql =
        "WITH latest AS ( " +
        "  SELECT t.category_id, MAX(t.completed_at) AS max_completed_at " +
        "  FROM ( " +
        "    SELECT q.category_id, a.completed_at " +
        "    FROM attempts a " +
        "    JOIN attempt_questions aq ON aq.attempt_id=a.id " +
        "    JOIN questions q ON q.id=aq.question_id " +
        "    WHERE a.user_id=? AND a.status='completed' " +
        "  ) t " +
        "  GROUP BY t.category_id " +
        ") " +
        "SELECT DISTINCT d.question_id " +
        "FROM attempts a " +
        "JOIN attempt_details d ON d.attempt_id=a.id " +
        "JOIN attempt_questions aq ON aq.attempt_id=a.id AND aq.question_id=d.question_id " +
        "JOIN questions q ON q.id=aq.question_id " +
        "JOIN latest L ON L.category_id=q.category_id AND L.max_completed_at=a.completed_at " +
        "WHERE a.user_id=? AND a.status='completed' AND d.is_correct=0 " +
        "ORDER BY d.question_id ASC";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, userId);
        ps.setLong(2, userId);
        try (ResultSet rs = ps.executeQuery()) {
            List<Long> ids = new ArrayList<>();
            while (rs.next()) ids.add(rs.getLong(1));
            return ids;
        }
    } catch (SQLException e) {
        // Fallback for MySQL without CTE support
        String fallback =
            "SELECT DISTINCT d.question_id " +
            "FROM attempts a " +
            "JOIN attempt_details d ON d.attempt_id=a.id " +
            "JOIN attempt_questions aq ON aq.attempt_id=a.id AND aq.question_id=d.question_id " +
            "JOIN questions q ON q.id=aq.question_id " +
            "JOIN ( " +
            "  SELECT x.category_id, MAX(x.completed_at) AS max_completed_at " +
            "  FROM ( " +
            "    SELECT q2.category_id AS category_id, a2.completed_at AS completed_at " +
            "    FROM attempts a2 " +
            "    JOIN attempt_questions aq2 ON aq2.attempt_id=a2.id " +
            "    JOIN questions q2 ON q2.id=aq2.question_id " +
            "    WHERE a2.user_id=? AND a2.status='completed' " +
            "  ) x " +
            "  GROUP BY x.category_id " +
            ") L ON L.category_id=q.category_id AND L.max_completed_at=a.completed_at " +
            "WHERE a.user_id=? AND a.status='completed' AND d.is_correct=0 " +
            "ORDER BY d.question_id ASC";
        try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(fallback)) {
            ps.setLong(1, userId);
            ps.setLong(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                List<Long> ids = new ArrayList<>();
                while (rs.next()) ids.add(rs.getLong(1));
                return ids;
            }
        }
    }
}

public List<Long> listWrongQuestionIds(long userId, long categoryId) throws SQLException {
    String sql =
        "WITH latest AS ( " +
        "  SELECT MAX(a.completed_at) AS max_completed_at " +
        "  FROM attempts a " +
        "  JOIN attempt_questions aq ON aq.attempt_id=a.id " +
        "  JOIN questions q ON q.id=aq.question_id " +
        "  WHERE a.user_id=? AND a.status='completed' AND q.category_id=? " +
        ") " +
        "SELECT d.question_id " +
        "FROM attempts a " +
        "JOIN attempt_details d ON d.attempt_id=a.id " +
        "JOIN attempt_questions aq ON aq.attempt_id=a.id AND aq.question_id=d.question_id " +
        "JOIN questions q ON q.id=aq.question_id " +
        "JOIN latest L ON L.max_completed_at=a.completed_at " +
        "WHERE a.user_id=? AND a.status='completed' AND q.category_id=? AND d.is_correct=0 " +
        "ORDER BY d.question_id ASC";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, userId);
        ps.setLong(2, categoryId);
        ps.setLong(3, userId);
        ps.setLong(4, categoryId);
        try (ResultSet rs = ps.executeQuery()) {
            List<Long> ids = new ArrayList<>();
            while (rs.next()) ids.add(rs.getLong(1));
            return ids;
        }
    } catch (SQLException e) {
        // Fallback without CTE
        String fallback =
            "SELECT d.question_id " +
            "FROM attempts a " +
            "JOIN attempt_details d ON d.attempt_id=a.id " +
            "JOIN attempt_questions aq ON aq.attempt_id=a.id AND aq.question_id=d.question_id " +
            "JOIN questions q ON q.id=aq.question_id " +
            "JOIN ( " +
            "  SELECT MAX(a2.completed_at) AS max_completed_at " +
            "  FROM attempts a2 " +
            "  JOIN attempt_questions aq2 ON aq2.attempt_id=a2.id " +
            "  JOIN questions q2 ON q2.id=aq2.question_id " +
            "  WHERE a2.user_id=? AND a2.status='completed' AND q2.category_id=? " +
            ") L ON L.max_completed_at=a.completed_at " +
            "WHERE a.user_id=? AND a.status='completed' AND q.category_id=? AND d.is_correct=0 " +
            "ORDER BY d.question_id ASC";
        try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(fallback)) {
            ps.setLong(1, userId);
            ps.setLong(2, categoryId);
            ps.setLong(3, userId);
            ps.setLong(4, categoryId);
            try (ResultSet rs = ps.executeQuery()) {
                List<Long> ids = new ArrayList<>();
                while (rs.next()) ids.add(rs.getLong(1));
                return ids;
            }
        }
    }
}

// ========== NEW: Filtered history + CSV export (kept) ==========

public int countUserAttempts(long userId, String status, Long categoryId, LocalDate from, LocalDate to) throws SQLException {
    StringBuilder sb = new StringBuilder("SELECT COUNT(*) FROM attempts a WHERE a.user_id=? ");
    List<Object> params = new ArrayList<>();
    params.add(userId);

    if (status != null && !status.isEmpty()) { sb.append("AND a.status=? "); params.add(status); }
    if (from != null) { sb.append("AND DATE(a.started_at) >= ? "); params.add(Date.valueOf(from)); }
    if (to != null) { sb.append("AND DATE(a.started_at) <= ? "); params.add(Date.valueOf(to)); }
    if (categoryId != null) {
        sb.append("AND EXISTS (SELECT 1 FROM attempt_questions aq JOIN questions q ON q.id=aq.question_id ")
          .append("WHERE aq.attempt_id=a.id AND q.category_id=?) ");
        params.add(categoryId);
    }
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sb.toString())) {
        bind(ps, params);
        try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getInt(1); }
    }
}

public List<AttemptHistoryRow> listUserAttempts(long userId, String status, Long categoryId,
                                                LocalDate from, LocalDate to, int page, int size) throws SQLException {
    int offset = Math.max(0, (page - 1) * size);
    StringBuilder sb = new StringBuilder();
    sb.append("SELECT a.id, a.started_at, a.completed_at, a.status, ")
      .append(" (SELECT COUNT(*) FROM attempt_questions aq WHERE aq.attempt_id=a.id) AS total_q, ")
      .append(" (SELECT COUNT(*) FROM attempt_details d WHERE d.attempt_id=a.id AND d.is_correct=1) AS correct_cnt, ")
      .append(" (SELECT q.category_id FROM attempt_questions aq2 JOIN questions q ON q.id=aq2.question_id WHERE aq2.attempt_id=a.id ORDER BY aq2.ord ASC LIMIT 1) AS cat_id, ")
      .append(" (SELECT c.name FROM categories c WHERE c.id = (SELECT q.category_id FROM attempt_questions aq3 JOIN questions q ON q.id=aq3.question_id WHERE aq3.attempt_id=a.id ORDER BY aq3.ord ASC LIMIT 1)) AS cat_name ")
      .append("FROM attempts a WHERE a.user_id=? ");
    List<Object> params = new ArrayList<>();
    params.add(userId);

    if (status != null && !status.isEmpty()) { sb.append("AND a.status=? "); params.add(status); }
    if (from != null) { sb.append("AND DATE(a.started_at) >= ? "); params.add(Date.valueOf(from)); }
    if (to != null) { sb.append("AND DATE(a.started_at) <= ? "); params.add(Date.valueOf(to)); }
    if (categoryId != null) {
        sb.append("AND EXISTS (SELECT 1 FROM attempt_questions aq JOIN questions q ON q.id=aq.question_id ")
          .append("WHERE aq.attempt_id=a.id AND q.category_id=?) ");
        params.add(categoryId);
    }

    sb.append("ORDER BY a.started_at DESC, a.id DESC LIMIT ? OFFSET ?");
    params.add(size);
    params.add(offset);

    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sb.toString())) {
        bind(ps, params);
        try (ResultSet rs = ps.executeQuery()) {
            List<AttemptHistoryRow> list = new ArrayList<>();
            while (rs.next()) {
                AttemptHistoryRow r = new AttemptHistoryRow();
                r.attemptId = rs.getLong(1);
                Timestamp st = rs.getTimestamp(2);
                r.startedAt = st != null ? st.toLocalDateTime() : null;
                Timestamp ct = rs.getTimestamp(3);
                r.completedAt = ct != null ? ct.toLocalDateTime() : null;
                r.status = rs.getString(4);
                r.totalQuestions = rs.getInt(5);
                r.correctCount = rs.getInt(6);
                r.percent = (r.totalQuestions > 0) ? (r.correctCount * 100.0 / r.totalQuestions) : 0.0;
                long catIdVal = rs.getLong(7);
                r.categoryId = rs.wasNull() ? null : catIdVal;
                r.categoryName = rs.getString(8);
                list.add(r);
            }
            return list;
        }
    }
}

public List<AttemptHistoryRow> listUserAttemptsForExport(long userId, String status, Long categoryId,
                                                         LocalDate from, LocalDate to, int maxRows) throws SQLException {
    int cap = Math.max(1, Math.min(maxRows, 5000));
    StringBuilder sb = new StringBuilder();
    sb.append("SELECT a.id, a.started_at, a.completed_at, a.status, ")
      .append(" (SELECT COUNT(*) FROM attempt_questions aq WHERE aq.attempt_id=a.id) AS total_q, ")
      .append(" (SELECT COUNT(*) FROM attempt_details d WHERE d.attempt_id=a.id AND d.is_correct=1) AS correct_cnt, ")
      .append(" (SELECT q.category_id FROM attempt_questions aq2 JOIN questions q ON q.id=aq2.question_id WHERE aq2.attempt_id=a.id ORDER BY aq2.ord ASC LIMIT 1) AS cat_id, ")
      .append(" (SELECT c.name FROM categories c WHERE c.id = (SELECT q.category_id FROM attempt_questions aq3 JOIN questions q ON q.id=aq3.question_id WHERE aq3.attempt_id=a.id ORDER BY aq3.ord ASC LIMIT 1)) AS cat_name ")
      .append("FROM attempts a WHERE a.user_id=? ");
    List<Object> params = new ArrayList<>();
    params.add(userId);

    if (status != null && !status.isEmpty()) { sb.append("AND a.status=? "); params.add(status); }
    if (from != null) { sb.append("AND DATE(a.started_at) >= ? "); params.add(Date.valueOf(from)); }
    if (to != null) { sb.append("AND DATE(a.started_at) <= ? "); params.add(Date.valueOf(to)); }
    if (categoryId != null) {
        sb.append("AND EXISTS (SELECT 1 FROM attempt_questions aq JOIN questions q ON q.id=aq.question_id ")
          .append("WHERE aq.attempt_id=a.id AND q.category_id=?) ");
        params.add(categoryId);
    }

    sb.append("ORDER BY a.started_at DESC, a.id DESC LIMIT ?");
    params.add(cap);

    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sb.toString())) {
        bind(ps, params);
        try (ResultSet rs = ps.executeQuery()) {
            List<AttemptHistoryRow> list = new ArrayList<>();
            while (rs.next()) {
                AttemptHistoryRow r = new AttemptHistoryRow();
                r.attemptId = rs.getLong(1);
                Timestamp st = rs.getTimestamp(2);
                r.startedAt = st != null ? st.toLocalDateTime() : null;
                Timestamp ct = rs.getTimestamp(3);
                r.completedAt = ct != null ? ct.toLocalDateTime() : null;
                r.status = rs.getString(4);
                r.totalQuestions = rs.getInt(5);
                r.correctCount = rs.getInt(6);
                r.percent = (r.totalQuestions > 0) ? (r.correctCount * 100.0 / r.totalQuestions) : 0.0;
                long catIdVal = rs.getLong(7);
                r.categoryId = rs.wasNull() ? null : catIdVal;
                r.categoryName = rs.getString(8);
                list.add(r);
            }
            return list;
        }
    }
}

// Helper to populate category filter dropdown from user’s history efficiently
public List<CategoryOption> getActiveCategoriesForUserHistory(long userId) throws SQLException {
    String sql =
        "SELECT DISTINCT q.category_id, c.name " +
        "FROM attempts a " +
        "JOIN attempt_questions aq ON aq.attempt_id=a.id " +
        "JOIN questions q ON q.id=aq.question_id " +
        "JOIN categories c ON c.id=q.category_id " +
        "WHERE a.user_id=? " +
        "ORDER BY c.name ASC";
    try (Connection c = getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
        ps.setLong(1, userId);
        try (ResultSet rs = ps.executeQuery()) {
            List<CategoryOption> list = new ArrayList<>();
            while (rs.next()) {
                CategoryOption co = new CategoryOption();
                co.id = rs.getLong(1);
                co.name = rs.getString(2);
                list.add(co);
            }
            return list;
        }
    }
}

public static class CategoryOption {
    public long id;
    public String name;
}
}