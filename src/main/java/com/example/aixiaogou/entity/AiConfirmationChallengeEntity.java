package com.example.aixiaogou.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("ai_confirmation_challenge")
public class AiConfirmationChallengeEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String challengeId;
    private Long userId;
    private String memoryId;
    private String action;
    private String targetType;
    private String targetId;
    private BigDecimal amount;
    private String snapshotSchema;
    private String snapshotFingerprint;
    private String snapshotJson;
    private String nonceHash;
    private String status;
    private String issuedRequestId;
    private String confirmationRequestId;
    private String resultReference;
    private String resultJson;
    private LocalDateTime expiresAt;
    private LocalDateTime consumedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getChallengeId() { return challengeId; }
    public void setChallengeId(String challengeId) { this.challengeId = challengeId; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getMemoryId() { return memoryId; }
    public void setMemoryId(String memoryId) { this.memoryId = memoryId; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getTargetType() { return targetType; }
    public void setTargetType(String targetType) { this.targetType = targetType; }
    public String getTargetId() { return targetId; }
    public void setTargetId(String targetId) { this.targetId = targetId; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getSnapshotSchema() { return snapshotSchema; }
    public void setSnapshotSchema(String snapshotSchema) { this.snapshotSchema = snapshotSchema; }
    public String getSnapshotFingerprint() { return snapshotFingerprint; }
    public void setSnapshotFingerprint(String snapshotFingerprint) { this.snapshotFingerprint = snapshotFingerprint; }
    public String getSnapshotJson() { return snapshotJson; }
    public void setSnapshotJson(String snapshotJson) { this.snapshotJson = snapshotJson; }
    public String getNonceHash() { return nonceHash; }
    public void setNonceHash(String nonceHash) { this.nonceHash = nonceHash; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getIssuedRequestId() { return issuedRequestId; }
    public void setIssuedRequestId(String issuedRequestId) { this.issuedRequestId = issuedRequestId; }
    public String getConfirmationRequestId() { return confirmationRequestId; }
    public void setConfirmationRequestId(String confirmationRequestId) { this.confirmationRequestId = confirmationRequestId; }
    public String getResultReference() { return resultReference; }
    public void setResultReference(String resultReference) { this.resultReference = resultReference; }
    public String getResultJson() { return resultJson; }
    public void setResultJson(String resultJson) { this.resultJson = resultJson; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDateTime expiresAt) { this.expiresAt = expiresAt; }
    public LocalDateTime getConsumedAt() { return consumedAt; }
    public void setConsumedAt(LocalDateTime consumedAt) { this.consumedAt = consumedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
