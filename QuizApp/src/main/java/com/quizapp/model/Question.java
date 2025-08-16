package com.quizapp.model;

public class Question {
    private Long id;
    private Long categoryId;
    private String questionText;
    private String questionType; // "single" or "multiple"
    private int marks;
    private boolean active;
    private int displayOrder; // gapless per-category sequence

    public Question() {}

    public Question(Long id, Long categoryId, String questionText, String questionType, int marks, boolean active, int displayOrder) {
        this.id = id;
        this.categoryId = categoryId;
        this.questionText = questionText;
        this.questionType = questionType;
        this.marks = marks;
        this.active = active;
        this.displayOrder = displayOrder;
    }

    public Long getId() { return id; }
    public Long getCategoryId() { return categoryId; }
    public String getQuestionText() { return questionText; }
    public String getQuestionType() { return questionType; }
    public int getMarks() { return marks; }
    public boolean isActive() { return active; }
    public int getDisplayOrder() { return displayOrder; }

    public void setId(Long id) { this.id = id; }
    public void setCategoryId(Long categoryId) { this.categoryId = categoryId; }
    public void setQuestionText(String questionText) { this.questionText = questionText; }
    public void setQuestionType(String questionType) { this.questionType = questionType; }
    public void setMarks(int marks) { this.marks = marks; }
    public void setActive(boolean active) { this.active = active; }
    public void setDisplayOrder(int displayOrder) { this.displayOrder = displayOrder; }
}
