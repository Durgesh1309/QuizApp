package com.quizapp.model;

import java.time.LocalDateTime;

public class Attempt {
    private Long id;
    private Long userId;
    private String userName;
    private String userEmail;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    private int score;
    private int total;
    private double percent;
    private int durationSeconds;
    private String status; // started, completed, abandoned

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public String getUserName() { return userName; }
    public String getUserEmail() { return userEmail; }
    public LocalDateTime getStartedAt() { return startedAt; }
    public LocalDateTime getCompletedAt() { return completedAt; }
    public int getScore() { return score; }
    public int getTotal() { return total; }
    public double getPercent() { return percent; }
    public int getDurationSeconds() { return durationSeconds; }
    public String getStatus() { return status; }

    public void setId(Long id) { this.id = id; }
    public void setUserId(Long userId) { this.userId = userId; }
    public void setUserName(String userName) { this.userName = userName; }
    public void setUserEmail(String userEmail) { this.userEmail = userEmail; }
    public void setStartedAt(LocalDateTime startedAt) { this.startedAt = startedAt; }
    public void setCompletedAt(LocalDateTime completedAt) { this.completedAt = completedAt; }
    public void setScore(int score) { this.score = score; }
    public void setTotal(int total) { this.total = total; }
    public void setPercent(double percent) { this.percent = percent; }
    public void setDurationSeconds(int durationSeconds) { this.durationSeconds = durationSeconds; }
    public void setStatus(String status) { this.status = status; }
}
