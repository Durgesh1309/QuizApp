package com.quizapp.web.admin;

import java.io.IOException;
import java.io.PrintWriter;
import java.sql.SQLException;
import java.util.List;

import com.quizapp.dao.CategoryDAO;
import com.quizapp.model.Category;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@WebServlet(urlPatterns = {
        "/admin/category/list",
        "/admin/category/create",
        "/admin/category/toggle",
        "/admin/category/rename"
})
public class CategoryServlet extends HttpServlet {

    private final CategoryDAO dao = new CategoryDAO();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String path = req.getServletPath();
        if ("/admin/category/list".equals(path)) {
            listPage(req, resp);
        } else {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
        req.setCharacterEncoding("UTF-8");
        String p = req.getServletPath();
        try {
            switch (p) {
                case "/admin/category/create":
                    create(req, resp); break;
                case "/admin/category/toggle":
                    toggle(req, resp); break;
                case "/admin/category/rename":
                    rename(req, resp); break;
                default:
                    resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private void listPage(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.setContentType("text/html; charset=UTF-8");
        PrintWriter out = resp.getWriter();
        String ctx = req.getContextPath(); // e.g., /QuizApp

        try {
            List<Category> cats = dao.listAll();
            out.println("<!DOCTYPE html><html><head><meta charset='UTF-8'>");
            out.println("<link rel='stylesheet' href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css'>");
            out.println("</head><body class='container p-3'>");
            out.println("<h3>Categories</h3>");

            // Create form (context-relative action for clarity)
            out.println("<form class='row g-3 mb-3' action='" + ctx + "/admin/category/create' method='post'>");
            out.println("<div class='col-auto'><input name='name' class='form-control' placeholder='New category name' required></div>");
            out.println("<div class='col-auto'><button class='btn btn-primary'>Add</button></div>");
            out.println("</form>");

            if (cats.isEmpty()) {
                out.println("<div class='alert alert-info'>No categories yet.</div>");
            } else {
                out.println("<table class='table table-bordered table-striped'><thead class='table-light'><tr>");
                out.println("<th>ID</th><th>Name</th><th>Active</th><th>Actions</th></tr></thead><tbody>");
                for (Category c : cats) {
                    out.println("<tr>");
                    out.println("<td>" + c.getId() + "</td>");
                    out.println("<td>" + escape(c.getName()) + "</td>");
                    out.println("<td>" + (c.isActive() ? "Yes" : "No") + "</td>");
                    out.println("<td class='text-nowrap'>");

                    // Toggle
                    out.println("<form action='" + ctx + "/admin/category/toggle' method='post' style='display:inline'>");
                    out.println("<input type='hidden' name='id' value='" + c.getId() + "'>");
                    out.println("<input type='hidden' name='active' value='" + (c.isActive() ? "0" : "1") + "'>");
                    out.println("<button class='btn btn-sm " + (c.isActive() ? "btn-warning" : "btn-success") + "'>"
                            + (c.isActive() ? "Deactivate" : "Activate") + "</button></form> ");

                    // Rename
                    out.println("<form action='" + ctx + "/admin/category/rename' method='post' style='display:inline'>");
                    out.println("<input type='hidden' name='id' value='" + c.getId() + "'>");
                    out.println("<input class='form-control d-inline' style='width:200px' name='newName' placeholder='New name' required>");
                    out.println("<button class='btn btn-sm btn-secondary ms-1'>Rename</button></form>");

                    out.println("</td></tr>");
                }
                out.println("</tbody></table>");
            }

            // Context-aware Back link to the admin dashboard
            out.println("<a class='btn btn-secondary mt-3' href='" + ctx + "/admin-dashboard.html'>Back</a>");

            out.println("</body></html>");
        } catch (Exception e) {
            out.println("<div class='alert alert-danger'>Error: " + escape(e.getMessage()) + "</div>");
        }
    }

    private void create(HttpServletRequest req, HttpServletResponse resp) throws SQLException, IOException {
        String name = req.getParameter("name");
        if (name != null && !name.trim().isEmpty()) {
            dao.create(name.trim());
        }
        resp.sendRedirect(req.getContextPath() + "/admin/category/list");
    }

    private void toggle(HttpServletRequest req, HttpServletResponse resp) throws SQLException, IOException {
        long id = Long.parseLong(req.getParameter("id"));
        boolean active = "1".equals(req.getParameter("active"));
        dao.toggleActive(id, active);
        resp.sendRedirect(req.getContextPath() + "/admin/category/list");
    }

    private void rename(HttpServletRequest req, HttpServletResponse resp) throws SQLException, IOException {
        long id = Long.parseLong(req.getParameter("id"));
        String newName = req.getParameter("newName");
        if (newName != null && !newName.trim().isEmpty()) {
            dao.rename(id, newName.trim());
        }
        resp.sendRedirect(req.getContextPath() + "/admin/category/list");
    }

    private static String escape(String s) {
        if (s == null) return "";
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");
    }
}
