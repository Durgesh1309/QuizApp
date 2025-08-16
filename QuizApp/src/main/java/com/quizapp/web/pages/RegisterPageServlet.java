package com.quizapp.web.pages;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.*;

@WebServlet("/register.page")
public class RegisterPageServlet extends HttpServlet {

    // Marker in the HTML where the alert should be injected
    private static final String ALERT_MARKER = "<div id=\"alertSpot\"></div>";

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        render(req, resp);
    }

    // Defensive: if someone POSTS to /register.page, treat as GET to avoid 405
    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        render(req, resp);
    }

    private void render(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
        resp.setContentType("text/html; charset=UTF-8");

        ServletContext ctx = getServletContext();
        try (InputStream in = ctx.getResourceAsStream("/register.html")) {
            if (in == null) {
                resp.getWriter().println("register.html not found in webapp root.");
                return;
            }
            try (BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                 PrintWriter out = resp.getWriter()) {

                String line;
                while ((line = br.readLine()) != null) {
                    // Inject alert fragment if marker exists and message attributes are present
                    if (line.contains(ALERT_MARKER) && hasMessage(req)) {
                        out.println(ALERT_MARKER);
                        RequestDispatcher rd = req.getRequestDispatcher("/fragments/alert");
                        rd.include(req, resp);
                    } else {
                        // Replace placeholders for previous values
                        line = line.replace("{{prevName}}", html(req.getAttribute("prevName")));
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

    private String html(Object o){
        if (o == null) return "";
        String s = String.valueOf(o);
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");
    }
}
