package com.quizapp.web.auth;

import com.quizapp.dao.UserDAO;
import com.quizapp.model.User;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.sql.SQLException;

@WebServlet("/login")
public class LoginServlet extends HttpServlet {


private final UserDAO userDAO = new UserDAO();

@Override
protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
    // Always render login page via page servlet (preserve any attributes)
    RequestDispatcher rd = req.getRequestDispatcher("/login.page");
    rd.forward(req, resp);
}

@Override
protected void doPost(HttpServletRequest req, HttpServletResponse resp)
        throws ServletException, IOException {
    req.setCharacterEncoding("UTF-8");

    String email = safe(req.getParameter("email"));
    String role = safe(req.getParameter("role"));       // "admin" or "user"
    String password = safe(req.getParameter("password"));

    // Minimal validation
    if (email.isBlank() || password.isBlank() || role.isBlank()) {
        attach(req, "error", "Please enter email, password, and role.", email);
        req.getRequestDispatcher("/login.page").forward(req, resp);
        return;
    }

    try {
        User user = userDAO.findByEmailRolePassword(email, role, password);
        if (user == null) {
            attach(req, "error", "Invalid credentials. Please try again.", email);
            req.getRequestDispatcher("/login.page").forward(req, resp);
            return;
        }
        HttpSession session = req.getSession(true);
        session.setAttribute("loggedUser", user);
        if ("admin".equals(user.getRole())) {
            resp.sendRedirect("admin-dashboard.html");
        } else {
            resp.sendRedirect("user-dashboard.html");
        }
    } catch (SQLException e) {
        attach(req, "error", "Server error. Please try again later.", email);
        req.getRequestDispatcher("/login.page").forward(req, resp);
    }
}

private void attach(HttpServletRequest req, String type, String msg, String prevEmail) {
    req.setAttribute("msgType", type);  // "success" | "error"
    req.setAttribute("msg", msg);
    req.setAttribute("prevEmail", prevEmail);
}

private String safe(String s){ return s == null ? "" : s.trim(); }
}