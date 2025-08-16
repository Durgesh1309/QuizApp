package com.quizapp.web.admin;

import com.quizapp.dao.QuestionDAO;
import com.quizapp.model.OptionItem;
import com.quizapp.model.Question;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;

import java.io.IOException;
import java.io.PrintWriter;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

@WebServlet(urlPatterns = {
        "/admin/question/list",
        "/admin/question/create",
        "/admin/question/update",
        "/admin/question/delete",
        "/admin/question/get",
        "/admin/question/options"
})
public class QuestionServlet extends HttpServlet {

    private final QuestionDAO dao = new QuestionDAO();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
        String p = req.getServletPath();
        switch (p) {
            case "/admin/question/list":     handleList(req, resp);        break;
            case "/admin/question/get":      handleGetQuestion(req, resp); break;
            case "/admin/question/options":  handleGetOptions(req, resp);  break;
            default: resp.sendError(HttpServletResponse.SC_NOT_FOUND);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
        String p = req.getServletPath();
        switch (p) {
            case "/admin/question/create": handleCreate(req, resp); break;
            case "/admin/question/update": handleUpdate(req, resp); break;
            case "/admin/question/delete": handleDelete(req, resp); break;
            default: resp.sendError(HttpServletResponse.SC_NOT_FOUND);
        }
    }

    // LIST (renders HTML table intended for iframe)
    private void handleList(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.setContentType("text/html; charset=UTF-8");
        PrintWriter out = resp.getWriter();
        String cat = req.getParameter("categoryId");
        String ctx = req.getContextPath();

        out.println(htmlStart());
        if (cat == null || cat.isEmpty()) {
            out.println("<div class='alert alert-danger'>categoryId is required.</div>");
            out.println(htmlEnd());
            return;
        }

        long categoryId = Long.parseLong(cat);
        try {
            var questions = dao.listByCategory(categoryId);

            out.println("<h4>Questions in Category ID " + categoryId + "</h4>");
            if (questions.isEmpty()) {
                out.println("<div class='alert alert-info'>No questions yet.</div>");
            } else {
                out.println("<table class='table table-bordered table-striped'><thead class='table-light'><tr>");
                out.println("<th>No.</th><th>ID</th><th>Text</th><th>Type</th><th>Marks</th><th>Actions</th>");
                out.println("</tr></thead><tbody>");
                for (var q : questions) {
                    out.println("<tr>");
                    out.println("<td>" + q.getDisplayOrder() + "</td>");
                    out.println("<td>" + q.getId() + "</td>");
                    out.println("<td style='max-width:500px;white-space:pre-wrap'>" + escape(q.getQuestionText()) + "</td>");
                    out.println("<td>" + escape(q.getQuestionType()) + "</td>");
                    out.println("<td>" + q.getMarks() + "</td>");
                    out.println("<td class='text-nowrap'>");

                    // Delete submits to top window to avoid reloading pages inside iframe
                    out.println("<form action='" + ctx + "/admin/question/delete' method='post' target='_top' style='display:inline' "
                            + "onsubmit='return confirm(\"Delete this question?\")'>");
                    out.println("<input type='hidden' name='questionId' value='" + q.getId() + "'>");
                    out.println("<input type='hidden' name='categoryId' value='" + categoryId + "'>");
                    out.println("<button class='btn btn-sm btn-danger'>Delete</button></form> ");

                    // Edit opens at top level
                    out.println("<a class='btn btn-sm btn-secondary' target='_top' "
                            + "href='" + ctx + "/admin-edit-question.html?questionId=" + q.getId() + "&categoryId=" + categoryId + "'>Edit</a>");

                    out.println("</td></tr>");
                }
                out.println("</tbody></table>");
            }

            out.println(htmlEnd());
        } catch (Exception e) {
            out.println("<div class='alert alert-danger'>Error: " + escape(e.getMessage()) + "</div>");
            out.println(htmlEnd());
        }
    }

    // CREATE
    private void handleCreate(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
        req.setCharacterEncoding("UTF-8");
        long categoryId = Long.parseLong(req.getParameter("categoryId"));
        String questionText = req.getParameter("questionText");
        String questionType = def(req.getParameter("questionType"), "single");
        int marks = parseInt(req.getParameter("marks"), 1);

        List<OptionItem> options = new ArrayList<>();
        addOption(options, req.getParameter("optionText1"), req.getParameter("isCorrect1"));
        addOption(options, req.getParameter("optionText2"), req.getParameter("isCorrect2"));
        addOption(options, req.getParameter("optionText3"), req.getParameter("isCorrect3"));
        addOption(options, req.getParameter("optionText4"), req.getParameter("isCorrect4"));

        String error = validateOptions(questionType, options);
        if (error != null) {
            sendValidationError(resp, error, req.getContextPath() + "/admin-add-question.html");
            return;
        }

        try {
            Question q = new Question();
            q.setCategoryId(categoryId);
            q.setQuestionText(questionText);
            q.setQuestionType(questionType);
            q.setMarks(marks);

            dao.createQuestion(q, options);
            resp.sendRedirect(req.getContextPath() + "/admin-questions-list.html?categoryId=" + categoryId);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // UPDATE
    private void handleUpdate(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
        req.setCharacterEncoding("UTF-8");
        long questionId = Long.parseLong(req.getParameter("questionId"));
        long categoryId = Long.parseLong(req.getParameter("categoryId"));
        String questionText = req.getParameter("questionText");
        String questionType = def(req.getParameter("questionType"), "single");
        int marks = parseInt(req.getParameter("marks"), 1);

        List<OptionItem> options = new ArrayList<>();
        addOption(options, req.getParameter("optionText1"), req.getParameter("isCorrect1"));
        addOption(options, req.getParameter("optionText2"), req.getParameter("isCorrect2"));
        addOption(options, req.getParameter("optionText3"), req.getParameter("isCorrect3"));
        addOption(options, req.getParameter("optionText4"), req.getParameter("isCorrect4"));

        String error = validateOptions(questionType, options);
        if (error != null) {
            sendValidationError(resp, error, req.getContextPath() + "/admin-edit-question.html?questionId=" + questionId + "&categoryId=" + categoryId);
            return;
        }

        try {
            Question q = new Question();
            q.setId(questionId);
            q.setQuestionText(questionText);
            q.setQuestionType(questionType);
            q.setMarks(marks);

            dao.updateQuestion(q);
            dao.replaceOptions(questionId, options);
            resp.sendRedirect(req.getContextPath() + "/admin-questions-list.html?categoryId=" + categoryId);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // DELETE
    private void handleDelete(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
        long questionId = Long.parseLong(req.getParameter("questionId"));
        long categoryId = Long.parseLong(req.getParameter("categoryId"));
        try {
            dao.deleteQuestion(questionId);
            resp.sendRedirect(req.getContextPath() + "/admin-questions-list.html?categoryId=" + categoryId);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // JSON: QUESTION
    private void handleGetQuestion(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String idStr = req.getParameter("questionId");
        if (idStr == null || idStr.isEmpty()) { resp.sendError(400, "questionId required"); return; }
        long qid = Long.parseLong(idStr);
        resp.setContentType("application/json; charset=UTF-8");
        try {
            Question q = dao.findById(qid);
            if (q == null) { resp.setStatus(404); resp.getWriter().write("{\"error\":\"Not found\"}"); return; }
            String json = "{"
                    + "\"id\":" + q.getId() + ","
                    + "\"categoryId\":" + q.getCategoryId() + ","
                    + "\"questionText\":\"" + js(q.getQuestionText()) + "\","
                    + "\"questionType\":\"" + js(q.getQuestionType()) + "\","
                    + "\"marks\":" + q.getMarks() + ","
                    + "\"displayOrder\":" + q.getDisplayOrder()
                    + "}";
            resp.getWriter().write(json);
        } catch (Exception e) {
            resp.setStatus(500); resp.getWriter().write("{\"error\":\"" + js(e.getMessage()) + "\"}");
        }
    }

    // JSON: OPTIONS
    private void handleGetOptions(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String idStr = req.getParameter("questionId");
        if (idStr == null || idStr.isEmpty()) { resp.sendError(400, "questionId required"); return; }
        long qid = Long.parseLong(idStr);
        resp.setContentType("application/json; charset=UTF-8");
        try {
            var opts = dao.listOptions(qid);
            StringBuilder sb = new StringBuilder(); sb.append("[");
            for (int i = 0; i < opts.size(); i++) {
                var o = opts.get(i);
                if (i > 0) sb.append(",");
                sb.append("{\"id\":").append(o.getId())
                  .append(",\"questionId\":").append(o.getQuestionId())
                  .append(",\"optionText\":\"").append(js(o.getOptionText())).append("\"")
                  .append(",\"isCorrect\":").append(o.isCorrect()).append("}");
            }
            sb.append("]");
            resp.getWriter().write(sb.toString());
        } catch (Exception e) {
            resp.setStatus(500); resp.getWriter().write("{\"error\":\"" + js(e.getMessage()) + "\"}");
        }
    }

    // Validation logic
    private String validateOptions(String questionType, List<OptionItem> options) {
        int total = 0, correct = 0;
        for (OptionItem o : options) {
            String t = o.getOptionText();
            if (t != null && !t.trim().isEmpty()) {
                total++;
                if (o.isCorrect()) correct++;
            }
        }
        if (total < 2) return "Please provide at least 2 options.";
        if ("single".equalsIgnoreCase(questionType)) {
            if (correct != 1) return "For single-correct questions, mark exactly 1 option as correct.";
        } else if ("multiple".equalsIgnoreCase(questionType)) {
            if (correct < 2) return "For multiple-correct questions, mark at least 2 options as correct.";
        } else {
            return "Invalid question type.";
        }
        return null;
    }

    private void addOption(List<OptionItem> list, String text, String flag) {
        if (text == null) return;
        String t = text.trim(); if (t.isEmpty()) return;
        OptionItem o = new OptionItem(); o.setOptionText(t); o.setCorrect("1".equals(flag)); list.add(o);
    }

    private void sendValidationError(HttpServletResponse resp, String msg, String backHref) throws IOException {
        resp.setContentType("text/html; charset=UTF-8");
        PrintWriter out = resp.getWriter();
        out.println(htmlStart());
        // Bust out of iframe if shown inside one
        out.println("<script>if(window.top!==window.self){window.top.location=window.location;}</script>");
        out.println("<div class='alert alert-danger'>" + escape(msg) + "</div>");
        out.println("<a class='btn btn-secondary' target='_top' href='" + backHref + "'>Back</a>");
        out.println(htmlEnd());
    }

    // Utilities
    private static String def(String v, String d){ return (v==null||v.isEmpty())?d:v; }
    private static int parseInt(String v, int d){ try { return Integer.parseInt(v);} catch(Exception e){ return d; } }
    private static String escape(String s){ if (s==null) return ""; return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;"); }
    private static String js(String s){ if (s==null) return ""; return s.replace("\\","\\\\").replace("\"","\\\"").replace("\r","\\r").replace("\n","\\n"); }
    private static String htmlStart(){
        return "<!DOCTYPE html><html><head><meta charset='UTF-8'>"
                + "<link rel='stylesheet' href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css'>"
                + "</head><body class='container p-3'>";
    }
    private static String htmlEnd(){ return "</body></html>"; }
}
