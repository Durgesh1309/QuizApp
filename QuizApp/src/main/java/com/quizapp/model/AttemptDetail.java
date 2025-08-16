package com.quizapp.model;

public class AttemptDetail {
    private Long id;
    private Long attemptId;
    private Long questionId;
    private String questionText;
    private String selectedOptionIds; // comma-separated
    private boolean correct;
    private int marksAwarded;

    public Long getId() { return id; }
    public Long getAttemptId() { return attemptId; }
    public Long getQuestionId() { return questionId; }
    public String getQuestionText() { return questionText; }
    public String getSelectedOptionIds() { return selectedOptionIds; }
    public boolean isCorrect() { return correct; }
    public int getMarksAwarded() { return marksAwarded; }

    public void setId(Long id) { this.id = id; }
    public void setAttemptId(Long attemptId) { this.attemptId = attemptId; }
    public void setQuestionId(Long questionId) { this.questionId = questionId; }
    public void setQuestionText(String questionText) { this.questionText = questionText; }
    public void setSelectedOptionIds(String selectedOptionIds) { this.selectedOptionIds = selectedOptionIds; }
    public void setCorrect(boolean correct) { this.correct = correct; }
    public void setMarksAwarded(int marksAwarded) { this.marksAwarded = marksAwarded; }
}
