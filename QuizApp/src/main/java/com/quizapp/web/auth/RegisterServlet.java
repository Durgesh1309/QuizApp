package com.quizapp.web.auth;

import com.quizapp.dao.UserDAO;
import com.quizapp.model.User;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.sql.SQLException;

@WebServlet("/register")
public class RegisterServlet extends HttpServlet {

    private final UserDAO userDAO = new UserDAO();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        // Always render the registration page via the page servlet
        RequestDispatcher rd = req.getRequestDispatcher("/register.page");
        rd.forward(req, resp);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        req.setCharacterEncoding("UTF-8");

        String name = safe(req.getParameter("name"));
        String email = safe(req.getParameter("email"));
        String password = safe(req.getParameter("password"));

        // Validate inputs
        String error = validateInputs(name, email, password);
        if (error != null) {
            attachMessage(req, "error", error, name, email);
            req.getRequestDispatcher("/register.page").forward(req, resp);
            return;
        }

        try {
            if (userDAO.emailExists(email)) {
                attachMessage(req, "error", "Email already registered. Please login.", name, email);
                req.getRequestDispatcher("/register.page").forward(req, resp);
                return;
            }

            User u = new User();
            u.setName(name.trim());
            u.setEmail(email.trim());
            u.setRole("user");
            u.setPassword(password); //hash in production

            if (userDAO.insertUser(u)) {
                attachMessage(req, "success", "Registration successful. You can now login.", "", "");
            } else {
                attachMessage(req, "error", "Registration failed. Please try again.", name, email);
            }
            req.getRequestDispatcher("/register.page").forward(req, resp);
        } catch (SQLException e) {
            attachMessage(req, "error", "Server error. Please try again later.", name, email);
            req.getRequestDispatcher("/register.page").forward(req, resp);
        }
    }

    private void attachMessage(HttpServletRequest req, String type, String msg, String prevName, String prevEmail) {
        req.setAttribute("msgType", type);     // success/error
        req.setAttribute("msg", msg);
        req.setAttribute("prevName", prevName);
        req.setAttribute("prevEmail", prevEmail);
    }

    private String validateInputs(String name, String email, String password) {
        if (name == null || name.isBlank()) return "Name is required.";
        String n = name.trim();
        if (n.length() < 2 || n.length() > 50) return "Name must be 2–50 characters.";
        if (!n.matches("^[A-Za-z .-]+$")) return "Name must contain only letters, spaces, dots, or hyphens (no numbers).";

        if (email == null || email.isBlank()) return "Email is required.";
        String e = email.trim();
        if (e.length() > 100) return "Email is too long.";
        if (!e.matches("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")) return "Invalid email format.";

        if (password == null || password.isBlank()) return "Password is required.";
        if (password.length() < 6) return "Password must be at least 6 characters.";
        return null;
    }

    private String safe(String s){ return s == null ? "" : s; }
}
