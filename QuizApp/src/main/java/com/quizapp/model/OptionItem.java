package com.quizapp.model;


public class OptionItem {
    private Long id;
    private Long questionId;
    private String optionText;
    private boolean correct;

    public OptionItem() {}

    public OptionItem(Long id, Long questionId, String optionText, boolean correct) {
        this.id = id;
        this.questionId = questionId;
        this.optionText = optionText;
        this.correct = correct;
    }

    public Long getId() { return id; }
    public Long getQuestionId() { return questionId; }
    public String getOptionText() { return optionText; }
    public boolean isCorrect() { return correct; }

    public void setId(Long id) { this.id = id; }
    public void setQuestionId(Long questionId) { this.questionId = questionId; }
    public void setOptionText(String optionText) { this.optionText = optionText; }
    public void setCorrect(boolean correct) { this.correct = correct; }
}
