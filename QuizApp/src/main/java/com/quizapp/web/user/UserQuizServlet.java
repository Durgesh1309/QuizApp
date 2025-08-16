package com.quizapp.web.user;

import com.quizapp.dao.AttemptDAO;
import com.quizapp.dao.CategoryDAO;
import com.quizapp.dao.QuestionDAO;
import com.quizapp.dao.UserDAO;
import com.quizapp.model.Category;
import com.quizapp.model.User;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.PrintWriter;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@WebServlet(urlPatterns = {
"/quiz/start",
"/quiz/create",
"/quiz/take",
"/quiz/answer",
"/quiz/finish",
"/quiz/result",
"/quiz/review",
"/quiz/final-result",
"/quiz/final-review",
"/quiz/history",
"/quiz/retake"
})
public class UserQuizServlet extends HttpServlet {


private final QuestionDAO questionDAO = new QuestionDAO();
private final AttemptDAO attemptDAO = new AttemptDAO();
private final UserDAO userDAO = new UserDAO();
private final CategoryDAO categoryDAO = new CategoryDAO();

private static final int DEFAULT_QUESTION_COUNT = 10;
private static final int DEFAULT_MINUTES = 30;

@Override
protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
    String p = req.getServletPath();
    switch (p) {
        case "/quiz/start": start(req, resp); break;
        case "/quiz/take": take(req, resp); break;
        case "/quiz/result": result(req, resp); break;
        case "/quiz/review": review(req, resp); break;
        case "/quiz/final-result": finalResult(req, resp); break;
        case "/quiz/final-review": finalReview(req, resp); break;
        case "/quiz/history": history(req, resp); break;
        case "/quiz/retake": retake(req, resp); break;
        default: resp.sendError(HttpServletResponse.SC_NOT_FOUND);
    }
}

@Override
protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
    String p = req.getServletPath();
    switch (p) {
        case "/quiz/create": create(req, resp); break;
        case "/quiz/answer": answer(req, resp); break;
        case "/quiz/finish": finish(req, resp); break;
        case "/quiz/retake": retake(req, resp); break;
        default: resp.sendError(HttpServletResponse.SC_NOT_FOUND);
    }
}

// Start or resume next category; if all done, jump to final-result
private void start(HttpServletRequest req, HttpServletResponse resp) throws IOException {
    String ctx = req.getContextPath();
    User user = currentUser(req);
    if (user == null) { resp.sendRedirect(ctx + "/login.html"); return; }

    try {
        Long ongoingAttemptId = attemptDAO.getLatestOngoingAttemptId(user.getId());
        if (ongoingAttemptId != null) {
            if (req.getSession(true).getAttribute("attemptStart:" + ongoingAttemptId) == null) {
                req.getSession(true).setAttribute("attemptStart:" + ongoingAttemptId, System.currentTimeMillis());
            }
            resp.sendRedirect(ctx + "/quiz/take?id=" + ongoingAttemptId + "&q=1");
            return;
        }

        List<Category> activeSeq = categoryDAO.listActiveInSequence();
        Set<Long> completed = userDAO.categoriesCompleted(user.getId());
        Long nextCategoryId = null;
        for (Category c : activeSeq) {
            if (!completed.contains(c.getId())) { nextCategoryId = c.getId(); break; }
        }
        if (nextCategoryId == null) { resp.sendRedirect(ctx + "/quiz/final-result"); return; }

        long attemptId = createAttemptForCategory(user.getId(), nextCategoryId);
        req.getSession(true).setAttribute("attemptStart:" + attemptId, System.currentTimeMillis());
        resp.sendRedirect(ctx + "/quiz/take?id=" + attemptId + "&q=1");
    } catch (Exception e) {
        writeError(resp, e.getMessage(), ctx + "/user-dashboard.html");
    }
}

private long createAttemptForCategory(long userId, long categoryId) throws SQLException {
    int count = DEFAULT_QUESTION_COUNT;
    int durationSeconds = DEFAULT_MINUTES * 60;

    List<Long> qIds = questionDAO.pickRandomQuestionIds(categoryId, count, -1);
    if (qIds.isEmpty()) throw new SQLException("No active questions in this category.");

    long attemptId = attemptDAO.createAttempt(userId, qIds.size(), durationSeconds);

    List<String> orders = new ArrayList<>();
    for (Long qid : qIds) {
        List<Long> optionIds = questionDAO.getOptionIds(qid);
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < optionIds.size(); i++) idx.add(i + 1);
        Collections.shuffle(idx);
        String order = idx.stream().map(String::valueOf).collect(Collectors.joining(","));
        orders.add(order);
    }
    attemptDAO.mapAttemptQuestions(attemptId, qIds, orders);
    return attemptId;
}

// Create attempt from explicit question IDs (used by wrong-only retakes)
private long createAttemptFromQuestionIds(long userId, List<Long> questionIds) throws SQLException {
    if (questionIds == null || questionIds.isEmpty()) throw new SQLException("No questions to create attempt.");
    int durationSeconds = DEFAULT_MINUTES * 60;
    long attemptId = attemptDAO.createAttempt(userId, questionIds.size(), durationSeconds);

    // Build shuffled option order per question
    List<String> orders = new ArrayList<>(questionIds.size());
    for (Long qid : questionIds) {
        List<Long> optionIds = questionDAO.getOptionIds(qid);
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < optionIds.size(); i++) idx.add(i + 1);
        Collections.shuffle(idx);
        String order = idx.stream().map(String::valueOf).collect(Collectors.joining(","));
        orders.add(order);
    }
    attemptDAO.mapAttemptQuestions(attemptId, questionIds, orders);
    return attemptId;
}

private void create(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
    String ctx = req.getContextPath();
    User user = currentUser(req);
    if (user == null) { resp.sendRedirect(ctx + "/login.html"); return; }
    Long categoryId = parseLong(req.getParameter("categoryId"));
    if (categoryId == null) { resp.sendRedirect(ctx + "/quiz/start"); return; }

    try {
        long attemptId = createAttemptForCategory(user.getId(), categoryId);
        req.getSession(true).setAttribute("attemptStart:" + attemptId, System.currentTimeMillis());
        resp.sendRedirect(ctx + "/quiz/take?id=" + attemptId + "&q=1");
    } catch (SQLException e) { throw new ServletException(e); }
}

private void take(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
    resp.setContentType("text/html; charset=UTF-8");
    PrintWriter out = resp.getWriter();
    String ctx = req.getContextPath();
    User user = currentUser(req);
    if (user == null) { resp.sendRedirect(ctx + "/login.html"); return; }

    Long attemptId = parseLong(req.getParameter("id"));
    int ord = Math.max(1, parseInt(req.getParameter("q"), 1));
    if (attemptId == null) { resp.sendRedirect(ctx + "/quiz/start"); return; }

    try {
        AttemptDAO.AttemptMeta meta = attemptDAO.loadAttemptMeta(attemptId);
        if (meta == null || meta.userId != user.getId()) { writeError(resp, "Attempt not found.", ctx + "/quiz/start"); return; }
        if (!"started".equals(meta.status)) { resp.sendRedirect(ctx + "/quiz/result?id=" + attemptId); return; }

        Object tickObj = req.getSession(true).getAttribute("attemptStart:" + attemptId);
        long startTick = (tickObj instanceof Long) ? (Long) tickObj : 0L;
        if (startTick == 0L) {
            req.getSession(true).setAttribute("attemptStart:" + attemptId, System.currentTimeMillis());
            startTick = (Long) req.getSession(true).getAttribute("attemptStart:" + attemptId);
        }
        long now = System.currentTimeMillis();
        long elapsed = (now - startTick) / 1000;
        if (elapsed >= meta.durationSeconds) { finalizeAttemptSafe(attemptId); resp.sendRedirect(ctx + "/quiz/result?id=" + attemptId); return; }
        int remaining = meta.durationSeconds - (int) elapsed;

        Integer totalQ = attemptDAO.countAttemptQuestions(attemptId);
        if (totalQ == null || totalQ <= 0) { writeError(resp, "Attempt has no questions.", ctx + "/quiz/start"); return; }
        if (ord > totalQ) ord = totalQ;

        AttemptDAO.AttemptQuestion aq = attemptDAO.fetchAttemptQuestion(attemptId, ord);
        if (aq == null) { writeError(resp, "Question not found.", ctx + "/quiz/start"); return; }

        Map<String, Object> qm = questionDAO.getQuestionMeta(aq.questionId);
        if (qm == null) { writeError(resp, "Question metadata missing.", ctx + "/quiz/start"); return; }

        com.quizapp.model.Question qMeta = questionDAO.findById(aq.questionId);
        String categoryNameForQuestion = (qMeta != null) ? questionDAO.getCategoryName(qMeta.getCategoryId()) : "Category";

        out.println(htmlStart());
        out.println("<div class='d-flex justify-content-between align-items-center mb-2'>");
        out.println("<h3>Category Quiz</h3>");
        out.println("<div class='badge bg-dark p-2'>Time left: <span id='timer'></span></div>");
        out.println("</div>");

        out.println("<div class='mb-1'><b>Category:</b> " + escape(categoryNameForQuestion) + "</div>");
        out.println("<div class='mb-2'><b>Question " + ord + " of " + totalQ + "</b></div>");
        out.println("<div class='mb-3' style='white-space:pre-wrap'>" + escape((String) qm.get("text")) + "</div>");

        String[] order = aq.optionOrder.split(",");
        List<Long> optionIds = questionDAO.getOptionIds(aq.questionId);
        List<Long> shownOptionIds = new ArrayList<>();
        for (String s : order) {
            int idx = Integer.parseInt(s) - 1;
            if (idx >= 0 && idx < optionIds.size()) shownOptionIds.add(optionIds.get(idx));
        }

        Map<Long,String> textMap = questionDAO.getOptionTextsByIds(shownOptionIds);
        String type = String.valueOf(qm.get("type"));
        String inputType = "single".equalsIgnoreCase(type) ? "radio" : "checkbox";

        out.println("<form action='" + ctx + "/quiz/answer' method='post' class='mb-3'>");
        out.println("<input type='hidden' name='attemptId' value='" + attemptId + "'>");
        out.println("<input type='hidden' name='questionId' value='" + aq.questionId + "'>");
        out.println("<input type='hidden' name='ord' value='" + ord + "'>");
        int i = 0;
        for (Long oid : shownOptionIds) {
            i++;
            String label = textMap.getOrDefault(oid, "Option");
            label = label == null ? "" : escape(label);
            out.println("<div class='form-check mb-2'>");
            out.println("<input class='form-check-input' type='" + inputType + "' name='opt' value='" + oid + "' id='opt" + i + "'>");
            out.println("<label class='form-check-label' for='opt" + i + "'>" + label + "</label>");
            out.println("</div>");
        }

        out.println("<div class='mt-3 d-flex gap-2'>");
        if (ord > 1) out.println("<a class='btn btn-secondary' href='" + ctx + "/quiz/take?id=" + attemptId + "&q=" + (ord - 1) + "'>Previous</a>");
        if (ord < totalQ) out.println("<button class='btn btn-primary' name='nav' value='next'>Save & Next</button>");
        out.println("<button class='btn btn-success' formaction='" + ctx + "/quiz/finish' name='finish' value='1'>Finish</button>");
        out.println("</div>");

        out.println("</form>");

        out.println("<script>");
        out.println("let remain=" + remaining + ";");
        out.println("function fmt(s){let m=Math.floor(s/60),sec=s%60;return (m+':'+(sec<10?'0':'')+sec);} ");
        out.println("function tick(){ if(remain<=0){ window.location='" + ctx + "/quiz/finish?id=" + attemptId + "'; return;} document.getElementById('timer').textContent=fmt(remain--); setTimeout(tick,1000);} tick();");
        out.println("</script>");

        out.println(htmlEnd());
    } catch (SQLException e) { throw new ServletException(e); }
}

private void answer(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
    String ctx = req.getContextPath();
    User user = currentUser(req);
    if (user == null) { resp.sendRedirect(ctx + "/login.html"); return; }

    Long attemptId = parseLong(req.getParameter("attemptId"));
    Long questionId = parseLong(req.getParameter("questionId"));
    int ord = Math.max(1, parseInt(req.getParameter("ord"), 1));
    String[] selected = req.getParameterValues("opt");
    if (attemptId == null || questionId == null) { resp.sendRedirect(ctx + "/quiz/start"); return; }

    try {
        AttemptDAO.AttemptMeta meta = attemptDAO.loadAttemptMeta(attemptId);
        if (meta == null || meta.userId != user.getId()) { resp.sendRedirect(ctx + "/quiz/start"); return; }
        if (!"started".equals(meta.status)) { resp.sendRedirect(ctx + "/quiz/result?id=" + attemptId); return; }

        Object tickObj = req.getSession(true).getAttribute("attemptStart:" + attemptId);
        long startTick = (tickObj instanceof Long) ? (Long) tickObj : 0L;
        long nowTick = System.currentTimeMillis();
        long elapsed = (startTick > 0) ? (nowTick - startTick) / 1000 : 0;
        if (elapsed >= meta.durationSeconds) { finalizeAttemptSafe(attemptId); resp.sendRedirect(ctx + "/quiz/result?id=" + attemptId); return; }

        Set<Long> correctSet = questionDAO.getCorrectOptionIds(questionId);
        Set<Long> selectedSet = new HashSet<>();
        if (selected != null) {
            for (String s : selected) {
                try { selectedSet.add(Long.parseLong(s)); } catch (NumberFormatException ignore) {}
            }
        }
        boolean correct = selectedSet.equals(correctSet);
        Map<String, Object> qm = questionDAO.getQuestionMeta(questionId);
        int marks = (correct) ? (int) qm.get("marks") : 0;

        String selectedCsv = selectedSet.stream().sorted().map(String::valueOf).collect(Collectors.joining(","));
        attemptDAO.upsertAnswer(attemptId, questionId, selectedCsv, correct, marks);

        String nav = req.getParameter("nav");
        if ("next".equals(nav)) resp.sendRedirect(ctx + "/quiz/take?id=" + attemptId + "&q=" + (ord + 1));
        else resp.sendRedirect(ctx + "/quiz/take?id=" + attemptId + "&q=" + ord);
    } catch (SQLException e) { throw new ServletException(e); }
}

private void finish(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
    String ctx = req.getContextPath();
    User user = currentUser(req);
    Long attemptId = parseLong(req.getParameter("id"));
    if (attemptId == null) attemptId = parseLong(req.getParameter("attemptId"));
    if (user == null || attemptId == null) { resp.sendRedirect(ctx + "/login.html"); return; }

    try {
        AttemptDAO.AttemptMeta meta = attemptDAO.loadAttemptMeta(attemptId);
        if (meta == null || meta.userId != user.getId()) { resp.sendRedirect(ctx + "/quiz/start"); return; }
        finalizeAttemptSafe(attemptId);
        resp.sendRedirect(ctx + "/quiz/result?id=" + attemptId);
    } catch (SQLException e) { throw new ServletException(e); }
}

// Per-category result page after finishing one category
private void result(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
    resp.setContentType("text/html; charset=UTF-8");
    PrintWriter out = resp.getWriter();
    String ctx = req.getContextPath();
    User user = currentUser(req);
    if (user == null) { resp.sendRedirect(ctx + "/login.html"); return; }
    Long attemptId = parseLong(req.getParameter("id"));
    if (attemptId == null) { resp.sendRedirect(ctx + "/quiz/start"); return; }

    try {
        AttemptDAO.AttemptMeta a = attemptDAO.loadAttemptMeta(attemptId);
        if (a == null || a.userId != user.getId()) { writeError(resp, "Attempt not found.", ctx + "/quiz/start"); return; }

        out.println(htmlStart());
        out.println("<h2>Category Completed</h2>");
        out.println("<p><b>Status:</b> " + escape(a.status) + "</p>");
        out.println("<p><b>Started:</b> " + safeTime(a.startedAt) + " &nbsp; <b>Completed:</b> " + safeTime(a.completedAt) + "</p>");

        boolean anyUnfinished = attemptDAO.hasUnfinishedAttempt(user.getId());
        List<Category> activeSeq = categoryDAO.listActiveInSequence();
        Set<Long> completed = userDAO.categoriesCompleted(user.getId());
        boolean allDone = true;
        for (Category c : activeSeq) {
            if (!completed.contains(c.getId())) { allDone = false; break; }
        }

        out.println("<div class='mt-3 d-flex flex-wrap gap-2'>");
        if (allDone && !anyUnfinished) {
            out.println("<a class='btn btn-success' href='" + ctx + "/quiz/final-result'>View Final Result</a>");
        } else {
            out.println("<a class='btn btn-primary' href='" + ctx + "/quiz/start'>Start Next Category</a>");
        }
        // Retake this category
        out.println("<form action='" + ctx + "/quiz/retake' method='post' class='d-inline'>");
        out.println("<input type='hidden' name='mode' value='sameCategory'>");
        out.println("<input type='hidden' name='attemptId' value='" + attemptId + "'>");
        out.println("<button class='btn btn-outline-primary'>Retake This Category</button>");
        out.println("</form>");

        // NEW: Retake wrong-only in this category
        out.println("<form action='" + ctx + "/quiz/retake' method='post' class='d-inline'>");
        out.println("<input type='hidden' name='mode' value='wrongOnlyCategory'>");
        out.println("<input type='hidden' name='attemptId' value='" + attemptId + "'>");
        out.println("<button class='btn btn-outline-warning'>Retake Wrong in This Category</button>");
        out.println("</form>");

        // Past scores
        out.println("<a class='btn btn-outline-secondary' href='" + ctx + "/quiz/history'>View Past Scores</a>");
        out.println("<a class='btn btn-secondary' href='" + ctx + "/user-dashboard.html'>Dashboard</a>");
        out.println("</div>");

        out.println(htmlEnd());
    } catch (SQLException e) { throw new ServletException(e); }
}

// Per-attempt review
private void review(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
    resp.setContentType("text/html; charset=UTF-8");
    PrintWriter out = resp.getWriter();
    String ctx = req.getContextPath();
    User user = currentUser(req);
    if (user == null) { resp.sendRedirect(ctx + "/login.html"); return; }
    Long attemptId = parseLong(req.getParameter("id"));
    if (attemptId == null) { resp.sendRedirect(ctx + "/quiz/start"); return; }

    try {
        AttemptDAO.AttemptMeta meta = attemptDAO.loadAttemptMeta(attemptId);
        if (meta == null || meta.userId != user.getId()) { writeError(resp, "Attempt not found.", ctx + "/quiz/start"); return; }
        if (!"completed".equalsIgnoreCase(meta.status)) {
            resp.sendRedirect(ctx + "/quiz/result?id=" + attemptId);
            return;
        }

        List<AttemptDAO.ReviewRow> rows = attemptDAO.getUserReview(attemptId);

        out.println(htmlStart());
        out.println("<h2>Category Review</h2>");
        if (rows.isEmpty()) {
            out.println("<div class='alert alert-info'>No review data available.</div>");
        } else {
            renderReviewList(out, rows, null);
        }
        out.println("<div class='mt-3'><a class='btn btn-secondary' href='" + ctx + "/quiz/result?id=" + attemptId + "'>Back</a></div>");
        out.println(htmlEnd());
    } catch (SQLException e) { throw new ServletException(e); }
}

// Final consolidated result: overall and category-wise
private void finalResult(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
resp.setContentType("text/html; charset=UTF-8");
PrintWriter out = resp.getWriter();
String ctx = req.getContextPath();
User user = currentUser(req);
if (user == null) { resp.sendRedirect(ctx + "/login.html"); return; }

String mode = Optional.ofNullable(req.getParameter("mode")).orElse("distinct"); // distinct | latest

try {
    if (attemptDAO.hasUnfinishedAttempt(user.getId())) { resp.sendRedirect(ctx + "/quiz/start"); return; }

    // Choose per-category data and overall line by mode
    List<AttemptDAO.CategorySummary> perCat;
    String headingNote;
    String colHeader;
    String overallLine;

    if ("latest".equalsIgnoreCase(mode)) {
        // Latest attempt per category
        perCat = attemptDAO.getUserCategoryLatestAttemptSummary(user.getId());
        headingNote = "<small class='text-muted ms-2'>(Latest attempt per category)</small>";
        colHeader = "Correct/Total (Latest)";

        // Keep your existing overall (it sums across all attempts). If you prefer, hide overall in latest mode:
        AttemptDAO.AllSummary overall = attemptDAO.getUserAllAttemptsSummary(user.getId());
        overallLine = "<p><b>Overall:</b> " + overall.correctCount + " / " + overall.totalQuestions + " (" + String.format("%.2f", overall.percent()) + "%)</p>";
    } else {
        // Distinct questions attempted and ever-correct
        perCat = attemptDAO.getUserCategorySummariesDistinct(user.getId());
        headingNote = "<small class='text-muted ms-2'>(Distinct questions attempted per category)</small>";
        colHeader = "Correct/Distinct";

        AttemptDAO.DistinctAllSummary distinctOverall = attemptDAO.getUserAllAttemptsSummaryDistinct(user.getId());
        overallLine = "<p><b>Overall:</b> " + distinctOverall.distinctEverCorrect + " / " + distinctOverall.distinctAttempted + " (" + String.format("%.2f", distinctOverall.percent()) + "%)</p>";
    }

    out.println(htmlStart());
    out.println("<h2>Final Result " + headingNote + "</h2>");
    out.println(overallLine);

    // Toggle links
    out.println("<div class='mb-2 d-flex gap-2'>");
    String base = ctx + "/quiz/final-result";
    if (!"distinct".equalsIgnoreCase(mode)) {
        out.println("<a class='btn btn-sm btn-outline-secondary' href='" + base + "?mode=distinct'>View Distinct</a>");
    } else {
        out.println("<button class='btn btn-sm btn-secondary' disabled>Distinct</button>");
    }
    if (!"latest".equalsIgnoreCase(mode)) {
        out.println("<a class='btn btn-sm btn-outline-secondary' href='" + base + "?mode=latest'>View Latest</a>");
    } else {
        out.println("<button class='btn btn-sm btn-secondary' disabled>Latest</button>");
    }
    out.println("</div>");

    if (perCat == null || perCat.isEmpty()) {
        out.println("<div class='alert alert-info'>No completed categories found.</div>");
    } else {
        out.println("<div class='table-responsive'><table class='table table-bordered align-middle'>");
        out.println("<thead class='table-light'><tr><th>#</th><th>Category</th><th>" + colHeader + "</th><th>%</th></tr></thead><tbody>");
        int i = 0;
        for (AttemptDAO.CategorySummary cs : perCat) {
            i++;
            double p = cs.totalQuestions > 0 ? (cs.correctCount * 100.0 / cs.totalQuestions) : 0.0;
            out.println("<tr>");
            out.println("<td>" + i + "</td>");
            out.println("<td>" + escape(cs.categoryName) + "</td>");
            out.println("<td>" + cs.correctCount + "/" + cs.totalQuestions + "</td>");
            out.println("<td>" + String.format("%.2f", p) + "</td>");
            out.println("</tr>");
        }
        out.println("</tbody></table></div>");
    }

    out.println("<div class='mt-3 d-flex flex-wrap gap-2'>");
    // Retake full test (restart sequence)
    out.println("<form action='" + ctx + "/quiz/retake' method='post' class='d-inline'>");
    out.println("<input type='hidden' name='mode' value='full'>");
    out.println("<button class='btn btn-primary'>Retake Full Test</button>");
    out.println("</form>");

    // Retake wrong-only across all categories
    out.println("<form action='" + ctx + "/quiz/retake' method='post' class='d-inline'>");
    out.println("<input type='hidden' name='mode' value='wrongOnly'>");
    out.println("<button class='btn btn-outline-warning'>Retake Wrong Across All Categories</button>");
    out.println("</form>");

    out.println("<a class='btn btn-outline-primary' href='" + ctx + "/quiz/final-review'>View All Questions & Answers</a>");
    out.println("<a class='btn btn-outline-secondary' href='" + ctx + "/quiz/history'>View Past Scores</a>");
    out.println("<a class='btn btn-secondary' href='" + ctx + "/user-dashboard.html'>Dashboard</a>");
    out.println("</div>");
    out.println(htmlEnd());
} catch (SQLException e) { throw new ServletException(e); }
}
// Final review grouped by category (with explanations if available)
private void finalReview(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
    resp.setContentType("text/html; charset=UTF-8");
    PrintWriter out = resp.getWriter();
    String ctx = req.getContextPath();
    User user = currentUser(req);
    if (user == null) { resp.sendRedirect(ctx + "/login.html"); return; }

    try {
        if (attemptDAO.hasUnfinishedAttempt(user.getId())) { resp.sendRedirect(ctx + "/quiz/start"); return; }

        Map<Long, List<AttemptDAO.ReviewRow>> byCategoryId = attemptDAO.getUserAllReviewGrouped(user.getId());
        if (byCategoryId.isEmpty()) {
            out.println(htmlStart());
            out.println("<div class='alert alert-info'>No completed attempts found.</div>");
            out.println("<a class='btn btn-secondary' href='" + ctx + "/quiz/final-result'>Back</a>");
            out.println(htmlEnd());
            return;
        }

        Map<Long, String> catNames = new LinkedHashMap<>();
        for (Long cid : byCategoryId.keySet()) {
            try { catNames.put(cid, questionDAO.getCategoryName(cid)); }
            catch (SQLException ignore) { catNames.put(cid, "Category " + cid); }
        }

        out.println(htmlStart());
        out.println("<h2>All Questions & Answers</h2>");
        out.println("<p class='text-muted'>Shown by category, only after all categories are finished.</p>");

        for (Map.Entry<Long, List<AttemptDAO.ReviewRow>> e : byCategoryId.entrySet()) {
            String cname = catNames.getOrDefault(e.getKey(), "Category");
            out.println("<h4 class='mt-4'>" + escape(cname) + "</h4>");
            renderReviewList(out, e.getValue(), questionDAO);
        }

        out.println("<div class='mt-3'><a class='btn btn-secondary' href='" + ctx + "/quiz/final-result'>Back to Final Result</a></div>");
        out.println(htmlEnd());
    } catch (SQLException e) { throw new ServletException(e); }
}

// Past scores page
private void history(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
    resp.setContentType("text/html; charset=UTF-8");
    PrintWriter out = resp.getWriter();
    String ctx = req.getContextPath();
    User user = currentUser(req);
    if (user == null) { resp.sendRedirect(ctx + "/login.html"); return; }

    int page = Math.max(1, parseInt(req.getParameter("page"), 1));
    int size = Math.max(1, Math.min(50, parseInt(req.getParameter("size"), 20)));

    try {
        List<AttemptDAO.AttemptHistoryRow> rows = attemptDAO.listUserAttempts(user.getId(), page, size);

        out.println(htmlStart());
        out.println("<h2>Past Scores</h2>");

        if (rows.isEmpty()) {
            out.println("<div class='alert alert-info'>No past attempts yet.</div>");
        } else {
            out.println("<div class='table-responsive'>");
            out.println("<table class='table table-striped align-middle'>");
            out.println("<thead><tr><th>Date</th><th>Category</th><th>Correct/Total</th><th>%</th><th>Status</th><th>Actions</th></tr></thead><tbody>");
            for (AttemptDAO.AttemptHistoryRow r : rows) {
                String date = safeTime(r.completedAt != null ? r.completedAt : r.startedAt);
                String cat = r.categoryName != null ? escape(r.categoryName) : "-";
                String ct = r.correctCount + "/" + r.totalQuestions;
                String pct = String.format("%.2f", r.percent);
                String status = escape(r.status);

                out.println("<tr>");
                out.println("<td>" + date + "</td>");
                out.println("<td>" + cat + "</td>");
                out.println("<td>" + ct + "</td>");
                out.println("<td>" + pct + "</td>");
                out.println("<td>" + status + "</td>");
                out.println("<td class='d-flex gap-2'>");
                out.println("<a class='btn btn-sm btn-outline-primary' href='" + ctx + "/quiz/result?id=" + r.attemptId + "'>View</a>");
                if ("completed".equalsIgnoreCase(r.status) && r.categoryId != null) {
                    out.println("<form action='" + ctx + "/quiz/retake' method='post' class='d-inline'>");
                    out.println("<input type='hidden' name='mode' value='sameCategory'>");
                    out.println("<input type='hidden' name='attemptId' value='" + r.attemptId + "'>");
                    out.println("<button class='btn btn-sm btn-outline-success'>Retake</button>");
                    out.println("</form>");
                }
                out.println("</td>");
                out.println("</tr>");
            }
            out.println("</tbody></table>");
            out.println("<div class='mt-2 d-flex gap-2'>");
            if (page > 1) out.println("<a class='btn btn-outline-secondary btn-sm' href='" + ctx + "/quiz/history?page=" + (page - 1) + "&size=" + size + "'>Prev</a>");
            out.println("<a class='btn btn-outline-secondary btn-sm' href='" + ctx + "/quiz/history?page=" + (page + 1) + "&size=" + size + "'>Next</a>");
            out.println("</div>");
            out.println("</div>");
        }

        out.println("<div class='mt-3'><a class='btn btn-secondary' href='" + ctx + "/user-dashboard.html'>Dashboard</a></div>");
        out.println(htmlEnd());
    } catch (SQLException e) { throw new ServletException(e); }
}

// Retake handler: full, sameCategory, wrongOnly, wrongOnlyCategory
private void retake(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
    String ctx = req.getContextPath();
    User user = currentUser(req);
    if (user == null) { resp.sendRedirect(ctx + "/login.html"); return; }

    String mode = Optional.ofNullable(req.getParameter("mode")).orElse("full");
    try {
        if ("sameCategory".equalsIgnoreCase(mode)) {
            Long fromAttemptId = parseLong(req.getParameter("attemptId"));
            if (fromAttemptId == null) { resp.sendRedirect(ctx + "/quiz/history"); return; }
            Long categoryId = attemptDAO.getAttemptCategoryId(fromAttemptId);
            if (categoryId == null) { writeError(resp, "Cannot determine category for retake.", ctx + "/quiz/history"); return; }
            long newAttemptId = createAttemptForCategory(user.getId(), categoryId);
            req.getSession(true).setAttribute("attemptStart:" + newAttemptId, System.currentTimeMillis());
            resp.sendRedirect(ctx + "/quiz/take?id=" + newAttemptId + "&q=1");
            return;

        } else if ("wrongOnly".equalsIgnoreCase(mode)) {
            List<Long> wrongQ = attemptDAO.listWrongQuestionIds(user.getId());
            if (wrongQ == null || wrongQ.isEmpty()) {
                showNoWrongFound(resp, ctx, "No wrong questions found in your recent attempts.", ctx + "/quiz/final-result");
                return;
            }
            long newAttemptId = createAttemptFromQuestionIds(user.getId(), wrongQ);
            req.getSession(true).setAttribute("attemptStart:" + newAttemptId, System.currentTimeMillis());
            resp.sendRedirect(ctx + "/quiz/take?id=" + newAttemptId + "&q=1");
            return;

        } else if ("wrongOnlyCategory".equalsIgnoreCase(mode)) {
            Long fromAttemptId = parseLong(req.getParameter("attemptId"));
            if (fromAttemptId == null) { writeError(resp, "Missing attempt for wrong-only retake.", ctx + "/quiz/history"); return; }
            Long categoryId = attemptDAO.getAttemptCategoryId(fromAttemptId);
            if (categoryId == null) { writeError(resp, "Cannot determine category for wrong-only retake.", ctx + "/quiz/history"); return; }
            List<Long> wrongQ = attemptDAO.listWrongQuestionIds(user.getId(), categoryId);
            if (wrongQ == null || wrongQ.isEmpty()) {
                showNoWrongFound(resp, ctx, "Great! No wrong questions found in this category.", ctx + "/quiz/result?id=" + fromAttemptId);
                return;
            }
            long newAttemptId = createAttemptFromQuestionIds(user.getId(), wrongQ);
            req.getSession(true).setAttribute("attemptStart:" + newAttemptId, System.currentTimeMillis());
            resp.sendRedirect(ctx + "/quiz/take?id=" + newAttemptId + "&q=1");
            return;

        } else {
            // Full restart: begin from first active category
            List<Category> activeSeq = categoryDAO.listActiveInSequence();
            if (activeSeq.isEmpty()) { writeError(resp, "No active categories available.", ctx + "/user-dashboard.html"); return; }
            long firstCategoryId = activeSeq.get(0).getId();
            long newAttemptId = createAttemptForCategory(user.getId(), firstCategoryId);
            req.getSession(true).setAttribute("attemptStart:" + newAttemptId, System.currentTimeMillis());
            resp.sendRedirect(ctx + "/quiz/take?id=" + newAttemptId + "&q=1");
            return;
        }
    } catch (SQLException e) { throw new ServletException(e); }
}

private void showNoWrongFound(HttpServletResponse resp, String ctx, String message, String backHref) throws IOException {
    resp.setContentType("text/html; charset=UTF-8");
    PrintWriter out = resp.getWriter();
    out.println("<!DOCTYPE html><html><head><meta charset='UTF-8'>"
            + "<meta name='viewport' content='width=device-width, initial-scale=1'>"
            + "<link rel='stylesheet' href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css'>"
            + "</head><body class='container p-3'>");
    out.println("<div class='alert alert-success'>" + escape(message) + "</div>");
    out.println("<div class='d-flex gap-2'>");
    out.println("<a class='btn btn-primary' href='" + backHref + "'>Back</a>");
    out.println("<a class='btn btn-outline-secondary' href='" + ctx + "/quiz/history'>Past Scores</a>");
    out.println("<a class='btn btn-outline-primary' href='" + ctx + "/quiz/start'>Start Next Category</a>");
    out.println("</div>");
    out.println("</body></html>");
}

// Render review list; if dao != null, try to include explanations
private void renderReviewList(PrintWriter out, List<AttemptDAO.ReviewRow> rows, QuestionDAO dao) throws SQLException {
    int qn = 0;
    Map<Long, String> explanations = new HashMap<>();
    if (dao != null && rows != null && !rows.isEmpty()) {
        List<Long> qids = rows.stream().map(r -> r.questionId).collect(Collectors.toList());
        try { explanations = dao.getExplanationsForQuestionIds(qids); }
        catch (SQLException ignore) { explanations = new HashMap<>(); }
    }

    for (AttemptDAO.ReviewRow r : rows) {
        qn++;
        Set<Long> selectedIds = new HashSet<>(r.selectedOptionIds);
        Set<Long> correctIds = new HashSet<>(r.correctOptionIds);

        List<String> selectedTexts = new ArrayList<>();
        List<String> correctTexts = new ArrayList<>();
        for (AttemptDAO.Option o : r.options) {
            if (selectedIds.contains(o.id)) selectedTexts.add(o.text == null ? "" : o.text);
            if (correctIds.contains(o.id)) correctTexts.add(o.text == null ? "" : o.text);
        }

        boolean isCorrect = r.isCorrect;

        out.println("<div class='card mb-3'>");
        out.println("<div class='card-header d-flex justify-content-between'>");
        out.println("<div><b>Q" + qn + ".</b> " + escape(r.questionText) + "</div>");
        out.println("<span class='badge " + (isCorrect ? "bg-success" : "bg-danger") + "'>" + (isCorrect ? "Correct" : "Wrong") + "</span>");
        out.println("</div>");
        out.println("<div class='card-body'>");

        out.println("<ul class='list-group'>");
        for (AttemptDAO.Option o : r.options) {
            boolean sel = selectedIds.contains(o.id);
            boolean corr = correctIds.contains(o.id);
            String itemClass = "list-group-item d-flex justify-content-between align-items-start";
            String endBadge = "";
            if (sel && corr) {
                itemClass += " list-group-item-success";
                endBadge = "<span class='badge bg-success'>Selected & Correct</span>";
            } else if (sel) {
                itemClass += " list-group-item-danger";
                endBadge = "<span class='badge bg-danger'>Selected</span>";
            } else if (corr) {
                itemClass += " list-group-item-warning";
                endBadge = "<span class='badge bg-warning text-dark'>Correct</span>";
            }
            out.println("<li class='" + itemClass + "'>");
            out.println("<div style='white-space:pre-wrap'>" + escape(o.text == null ? "" : o.text) + "</div>");
            out.println(endBadge);
            out.println("</li>");
        }
        out.println("</ul>");

        if (!isCorrect) {
            out.println("<div class='mt-3'>");
            out.println("<div><b>Your answer:</b> " + escape(joinOrDash(selectedTexts)) + "</div>");
            out.println("<div><b>Correct answer:</b> " + escape(joinOrDash(correctTexts)) + "</div>");
            out.println("</div>");
        }

        String exp = explanations.get(r.questionId);
        if (exp != null && !exp.trim().isEmpty()) {
            out.println("<div class='mt-3 p-2 border rounded bg-light'>");
            out.println("<div class='fw-bold mb-1'>Explanation</div>");
            out.println("<div style='white-space:pre-wrap'>" + escape(exp) + "</div>");
            out.println("</div>");
        }

        out.println("</div>");
        out.println("</div>");
    }
}

private void renderReviewList(PrintWriter out, List<AttemptDAO.ReviewRow> rows) {
    try { renderReviewList(out, rows, null); } catch (SQLException ignore) {}
}

// Helpers
private User currentUser(HttpServletRequest req) {
    if (req.getSession(false) == null) return null;
    Object o = req.getSession(false).getAttribute("loggedUser");
    return (o instanceof User) ? (User) o : null;
}
private Long parseLong(String s){ try { return (s==null||s.isEmpty())?null:Long.parseLong(s);} catch(Exception e){ return null; } }
private Integer parseInt(String s, int def){ try { return (s==null||s.isEmpty())?def:Integer.parseInt(s);} catch(Exception e){ return def; } }
private void finalizeAttemptSafe(long attemptId) throws SQLException { attemptDAO.finalizeAttempt(attemptId); }
private static String safeTime(LocalDateTime t){ return (t==null) ? "-" : t.toString().replace('T',' '); }
private static String escape(String s){ if (s==null) return ""; return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;"); }
private static void writeError(HttpServletResponse resp, String msg, String backHref) throws IOException {
    resp.setContentType("text/html; charset=UTF-8");
    PrintWriter out = resp.getWriter();
    out.println("<!DOCTYPE html><html><head><meta charset='UTF-8'>"
            + "<meta name='viewport' content='width=device-width, initial-scale=1'>"
            + "<link rel='stylesheet' href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css'>"
            + "</head><body class='container p-3'>");
    out.println("<div class='alert alert-danger'>" + escape(msg) + "</div>");
    out.println("<a class='btn btn-secondary' href='" + backHref + "'>Back</a>");
    out.println("</body></html>");
}
private static String htmlStart(){
    return "<!DOCTYPE html><html><head><meta charset='UTF-8'>"
            + "<meta name='viewport' content='width=device-width, initial-scale=1'>"
            + "<link rel='stylesheet' href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css'>"
            + "</head><body class='container p-3'>";
}
private static String htmlEnd(){ return "</body></html>"; }
private static String joinOrDash(List<String> items) {
    if (items == null || items.isEmpty()) return "-";
    return String.join(", ", items);
}
}