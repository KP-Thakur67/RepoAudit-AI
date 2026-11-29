package com.repoaudit.worker.scanner.gitleaks;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public class GitleaksFindingDto {

    @JsonProperty("Description")
    private String description;

    @JsonProperty("StartLine")
    private Integer startLine;

    @JsonProperty("EndLine")
    private Integer endLine;

    @JsonProperty("StartColumn")
    private Integer startColumn;

    @JsonProperty("EndColumn")
    private Integer endColumn;

    @JsonProperty("Match")
    private String match;

    @JsonProperty("Secret")
    private String secret;

    @JsonProperty("File")
    private String file;

    @JsonProperty("RuleID")
    private String ruleID;

    @JsonProperty("Entropy")
    private Double entropy;

    public GitleaksFindingDto() {}

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Integer getStartLine() {
        return startLine;
    }

    public void setStartLine(Integer startLine) {
        this.startLine = startLine;
    }

    public Integer getEndLine() {
        return endLine;
    }

    public void setEndLine(Integer endLine) {
        this.endLine = endLine;
    }

    public Integer getStartColumn() {
        return startColumn;
    }

    public void setStartColumn(Integer startColumn) {
        this.startColumn = startColumn;
    }

    public Integer getEndColumn() {
        return endColumn;
    }

    public void setEndColumn(Integer endColumn) {
        this.endColumn = endColumn;
    }

    public String getMatch() {
        return match;
    }

    public void setMatch(String match) {
        this.match = match;
    }

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public String getFile() {
        return file;
    }

    public void setFile(String file) {
        this.file = file;
    }

    public String getRuleID() {
        return ruleID;
    }

    public void setRuleID(String ruleID) {
        this.ruleID = ruleID;
    }

    public Double getEntropy() {
        return entropy;
    }

    public void setEntropy(Double entropy) {
        this.entropy = entropy;
    }
}