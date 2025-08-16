package com.quizapp.web.pages;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;

@WebServlet("/login.page")
public class LoginPageServlet extends HttpServlet {


private static final String ALERT_MARKER = "<div id=\"alertSpot\"></div>";

@Override
protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
    render(req, resp);
}

@Override
protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
    // Defensive: treat POST to /login.page as GET to avoid 405
    render(req, resp);
}

private void render(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
    resp.setContentType("text/html; charset=UTF-8");

    // Load static HTML from the webapp root
    ServletContext ctx = getServletContext();
    try (InputStream in = ctx.getResourceAsStream("/login.html")) {
        if (in == null) {
            resp.getWriter().println("login.html not found in webapp root (src/main/webapp/login.html).");
            return;
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
             PrintWriter out = resp.getWriter()) {

            String line;
            while ((line = br.readLine()) != null) {
                // Include alert fragment right after the marker if a message is present
                if (line.contains(ALERT_MARKER) && hasMessage(req)) {
                    out.println(ALERT_MARKER);
                    RequestDispatcher rd = req.getRequestDispatcher("/fragments/alert");
                    rd.include(req, resp);
                } else {
                    // Replace placeholders
                    line = line.replace("{{prevEmail}}", html(req.getAttribute("prevEmail")));
                    out.println(line);
                }
            }
        }
    }
}

private boolean hasMessage(HttpServletRequest req) {
    return req.getAttribute("msgType") != null && req.getAttribute("msg") != null;
}

private String html(Object o) {
    if (o == null) return "";
    String s = String.valueOf(o);
    return s.replace("&","&amp;")
            .replace("<","&lt;")
            .replace(">","&gt;")
            .replace("\"","&quot;");
}
}