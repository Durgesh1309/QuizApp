package com.quizapp.fragment;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

@WebServlet("/fragments/alert")
public class AlertFragmentServlet extends HttpServlet {
    @Override
    protected void service(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Object typeObj = req.getAttribute("msgType");
        Object msgObj = req.getAttribute("msg");
        if (typeObj == null || msgObj == null) return;

        String type = String.valueOf(typeObj);
        String msg = String.valueOf(msgObj);
        String css = "success".equalsIgnoreCase(type) ? "alert-success" : "alert-danger";

        resp.getWriter().println(
            "<div class=\"alert " + css + " alert-dismissible fade show\" role=\"alert\">" +
            escape(msg) +
            "<button type=\"button\" class=\"btn-close\" data-bs-dismiss=\"alert\" aria-label=\"Close\"></button>" +
            "</div>"
        );
    }

    private static String escape(String s){
        if (s == null) return "";
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");
    }
}
