package com.quizapp.web.admin;

import java.io.IOException;
import java.io.PrintWriter;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

import com.quizapp.dao.AttemptDAO;
import com.quizapp.model.Attempt;
import com.quizapp.model.AttemptDetail;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@WebServlet(urlPatterns = {
"/admin/attempts",
"/admin/attempt/details"
})
public class AttemptServlet extends HttpServlet {


private final AttemptDAO dao = new AttemptDAO();

@Override
protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
    String p = req.getServletPath();
    switch (p) {
        case "/admin/attempts": list(req, resp); break;
        case "/admin/attempt/details": details(req, resp); break;
        default: resp.sendError(HttpServletResponse.SC_NOT_FOUND);
    }
}

private void list(HttpServletRequest req, HttpServletResponse resp) throws IOException {
    resp.setContentType("text/html; charset=UTF-8");
    PrintWriter out = resp.getWriter();
    String ctx = req.getContextPath();

    Long userId = parseLong(req.getParameter("userId"));
    String status = sanitizeStatus(req.getParameter("status"));
    LocalDate from = parseDate(req.getParameter("from"));
    LocalDate to = parseDate(req.getParameter("to"));
    int page = parseInt(req.getParameter("page"), 1);
    int size = clamp(parseInt(req.getParameter("size"), 20), 5, 200);

    try {
        int totalRows = dao.countAttempts(userId, status, from, to);
        int totalPages = Math.max(1, (int)Math.ceil(totalRows / (double)size));
        page = Math.min(Math.max(1, page), totalPages);
        List<Attempt> attempts = dao.listAttempts(userId, status, from, to, page, size);

        out.println(htmlStart());
        out.println("<h1 class='mb-3'>User Attempts</h1>");

        out.println("<form class='row gy-2 gx-2 mb-3' action='" + ctx + "/admin/attempts' method='get'>");
        out.println("<div class='col-auto'><input class='form-control' type='number' name='userId' placeholder='User ID' value='" + val(userId) + "'></div>");
        out.println("<div class='col-auto'><select class='form-select' name='status'>");
        out.println(option("", "Any", status));
        out.println(option("started", "Started", status));
        out.println(option("completed", "Completed", status));
        out.println(option("abandoned", "Abandoned", status));
        out.println("</select></div>");
        out.println("<div class='col-auto'><input class='form-control' type='date' name='from' value='" + dateVal(from) + "'></div>");
        out.println("<div class='col-auto'><input class='form-control' type='date' name='to' value='" + dateVal(to) + "'></div>");
        out.println("<div class='col-auto'><input class='form-control' type='number' min='5' max='200' name='size' value='" + size + "'></div>");
        out.println("<div class='col-auto'><button class='btn btn-primary'>Filter</button></div>");
        out.println("<div class='col-auto'><a class='btn btn-secondary' href='" + ctx + "/admin-dashboard.html'>Back</a></div>");
        out.println("</form>");

        if (attempts.isEmpty()) {
            out.println("<div class='alert alert-info'>No attempts found with current filters.</div>");
        } else {
            out.println("<div class='table-responsive'><table class='table table-striped table-bordered align-middle'>");
            out.println("<thead class='table-light'><tr>");
            out.println("<th>ID</th><th>User</th><th>Email</th><th>Started</th><th>Completed</th><th>Correct/Total</th><th>%</th><th>Duration</th><th>Status</th><th>Action</th>");
            out.println("</tr></thead><tbody>");
            for (Attempt a : attempts) {
                out.println("<tr>");
                out.println("<td>" + a.getId() + "</td>");
                out.println("<td>" + escape(a.getUserName()) + " (ID " + a.getUserId() + ")</td>");
                out.println("<td>" + escape(a.getUserEmail()) + "</td>");
                out.println("<td>" + time(a.getStartedAt()) + "</td>");
                out.println("<td>" + time(a.getCompletedAt()) + "</td>");
                out.println("<td>" + a.getScore() + "/" + a.getTotal() + "</td>");
                out.println("<td>" + String.format("%.2f", a.getPercent()) + "</td>");
                out.println("<td>" + formatDuration(a.getDurationSeconds()) + "</td>");
                out.println("<td>" + escape(a.getStatus()) + "</td>");
                out.println("<td><a class='btn btn-sm btn-primary' href='" + ctx + "/admin/attempt/details?id=" + a.getId() + "'>View</a></td>");
                out.println("</tr>");
            }
            out.println("</tbody></table></div>");

            out.println("<nav><ul class='pagination'>");
            for (int p = 1; p <= totalPages; p++) {
                String active = (p == page) ? " active" : "";
                out.println("<li class='page-item" + active + "'><a class='page-link' href='" + ctx + "/admin/attempts?userId="
                        + val(userId) + "&status=" + safe(status)
                        + "&from=" + dateVal(from) + "&to=" + dateVal(to)
                        + "&size=" + size + "&page=" + p + "'>" + p + "</a></li>");
            }
            out.println("</ul></nav>");
        }
        out.println(htmlEnd());
    } catch (Exception e) {
        out.println(htmlStart());
        out.println("<div class='alert alert-danger'>Error: " + escape(e.getMessage()) + "</div>");
        out.println("<a class='btn btn-secondary' href='" + ctx + "/admin-dashboard.html'>Back</a>");
        out.println(htmlEnd());
    }
}

private void details(HttpServletRequest req, HttpServletResponse resp) throws IOException {
    resp.setContentType("text/html; charset=UTF-8");
    PrintWriter out = resp.getWriter();
    String ctx = req.getContextPath();

    Long id = parseLong(req.getParameter("id"));
    if (id == null) { resp.sendRedirect(ctx + "/admin/attempts"); return; }

    try {
        Attempt attempt = dao.getAttempt(id);
        if (attempt == null) {
            out.println(htmlStart());
            out.println("<div class='alert alert-warning'>Attempt not found.</div>");
            out.println("<a class='btn btn-secondary' href='" + ctx + "/admin/attempts'>Back</a>");
            out.println(htmlEnd());
            return;
        }
        List<AttemptDetail> details = dao.getAttemptDetails(id);

        out.println(htmlStart());
        out.println("<h2>Attempt #" + attempt.getId() + "</h2>");
        out.println("<p><b>User:</b> " + escape(attempt.getUserName()) + " (ID " + attempt.getUserId() + ", " + escape(attempt.getUserEmail()) + ")</p>");
        out.println("<p><b>Started:</b> " + time(attempt.getStartedAt()) + " &nbsp; <b>Completed:</b> " + time(attempt.getCompletedAt()) + "</p>");
        out.println("<p><b>Correct:</b> " + attempt.getScore() + "/" + attempt.getTotal() + " (" + String.format("%.2f", attempt.getPercent()) + "%) &nbsp; <b>Duration:</b> " + formatDuration(attempt.getDurationSeconds()) + " &nbsp; <b>Status:</b> " + escape(attempt.getStatus()) + "</p>");
        out.println("<hr>");

        if (details.isEmpty()) {
            out.println("<div class='alert alert-info'>No per-question details stored for this attempt.</div>");
        } else {
            out.println("<div class='table-responsive'><table class='table table-bordered'>");
            out.println("<thead class='table-light'><tr><th>#</th><th>Question</th><th>Selected Option IDs</th><th>Correct</th><th>Marks</th></tr></thead><tbody>");
            int i = 0;
            for (AttemptDetail d : details) {
                out.println("<tr>");
                out.println("<td>" + (++i) + "</td>");
                out.println("<td style='max-width:600px;white-space:pre-wrap'>" + escape(d.getQuestionText()) + "</td>");
                out.println("<td>" + escape(d.getSelectedOptionIds()) + "</td>");
                out.println("<td>" + (d.isCorrect() ? "<span class='badge bg-success'>Yes</span>" : "<span class='badge bg-danger'>No</span>") + "</td>");
                out.println("<td>" + d.getMarksAwarded() + "</td>");
                out.println("</tr>");
            }
            out.println("</tbody></table></div>");
        }
        out.println("<a class='btn btn-secondary' href='" + ctx + "/admin/attempts'>Back</a>");
        out.println(htmlEnd());
    } catch (Exception e) {
        out.println(htmlStart());
        out.println("<div class='alert alert-danger'>Error: " + escape(e.getMessage()) + "</div>");
        out.println("<a class='btn btn-secondary' href='" + ctx + "/admin/attempts'>Back</a>");
        out.println(htmlEnd());
    }
}

// Helpers
private Long parseLong(String s) {
    try { if (s == null || s.isEmpty()) return null; return Long.parseLong(s); }
    catch (NumberFormatException e) { return null; }
}
private int parseInt(String s, int def) {
    try { return (s == null || s.isEmpty()) ? def : Integer.parseInt(s); }
    catch (NumberFormatException e) { return def; }
}
private int clamp(int v, int lo, int hi){ return Math.max(lo, Math.min(hi, v)); }
private LocalDate parseDate(String s) {
    try { return (s == null || s.isEmpty()) ? null : LocalDate.parse(s); }
    catch (DateTimeParseException e) { return null; }
}
private String sanitizeStatus(String s) {
    if (s == null || s.isEmpty()) return null;
    s = s.trim().toLowerCase();
    return (s.equals("started") || s.equals("completed") || s.equals("abandoned")) ? s : null;
}
private String option(String v, String label, String current) {
    boolean sel = (current == null && (v == null || v.isEmpty())) || (current != null && current.equals(v));
    return "<option value='" + safe(v) + "'" + (sel ? " selected" : "") + ">" + escape(label) + "</option>";
}
private String val(Object o){ return (o == null) ? "" : String.valueOf(o); }
private String safe(String s){ return (s == null) ? "" : s; }
private String dateVal(LocalDate d){ return (d == null) ? "" : d.toString(); }
private String time(java.time.LocalDateTime dt){ return (dt == null) ? "-" : dt.toString().replace('T',' '); }
private String formatDuration(int sec){
    int h = sec/3600, m = (sec%3600)/60, s = sec%60;
    if (h > 0) return String.format("%dh %02dm %02ds", h, m, s);
    if (m > 0) return String.format("%dm %02ds", m, s);
    return s + "s";
}
private static String escape(String s){ if (s==null) return ""; return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;"); }
private static String htmlStart(){
    return "<!DOCTYPE html><html><head><meta charset='UTF-8'>"
            + "<meta name='viewport' content='width=device-width, initial-scale=1'>"
            + "<link rel='stylesheet' href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css'>"
            + "</head><body class='container p-3'>";
}
private static String htmlEnd(){ return "</body></html>"; }
}