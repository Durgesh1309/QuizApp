package com.quizapp.security;

import com.quizapp.model.User;
import jakarta.servlet.*;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.*;

import java.io.IOException;

@WebFilter(urlPatterns = {
        "/admin-dashboard.html",
        "/admin-questions-list.html",
        "/admin-add-question.html",
        "/admin-edit-question.html",
        "/user-dashboard.html",
        "/quiz/*",
        "/admin/*"
})
public class AuthFilter implements Filter {
    @Override public void init(FilterConfig filterConfig) {}
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;

        HttpSession session = req.getSession(false);
        User user = (session != null) ? (User) session.getAttribute("loggedUser") : null;

        String path = req.getServletPath();
        if (user == null) {
            resp.sendRedirect(req.getContextPath() + "/login.html");
            return;
        }
        String role = user.getRole(); // "admin" or "user"
        if (path.startsWith("/admin") && !"admin".equals(role)) {
            resp.sendRedirect(req.getContextPath() + "/login.html");
            return;
        }
        chain.doFilter(request, response);
    }
    @Override public void destroy() {}
}
