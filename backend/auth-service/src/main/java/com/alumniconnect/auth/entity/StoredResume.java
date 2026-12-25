package com.alumniconnect.auth.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Persistent database storage for Student and Alumni resume binaries.
 * Kept separate from Student and Alumni entities so directory and login queries never load BLOBs.
 */
@Entity
@Table(
    name = "STORED_RESUME",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_stored_resume_owner",
        columnNames = {"OWNER_TYPE", "OWNER_ID"}
    )
)
public class StoredResume {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ID")
    private Long id;

    @Column(name = "OWNER_TYPE", nullable = false, length = 20)
    private String ownerType;

    @Column(name = "OWNER_ID", nullable = false)
    private Integer ownerId;

    @Column(name = "FILE_NAME", nullable = false, length = 255)
    private String fileName;

    @Column(name = "CONTENT_TYPE", nullable = false, length = 150)
    private String contentType;

    @Column(name = "FILE_SIZE", nullable = false)
    private Long fileSize;

    @Lob
    @Column(name = "FILE_DATA", nullable = false, columnDefinition = "LONGBLOB")
    private byte[] fileData;

    @Column(name = "UPDATED_AT", nullable = false)
    private LocalDateTime updatedAt;

    public StoredResume() {
    }

    public StoredResume(
            String ownerType,
            Integer ownerId,
            String fileName,
            String contentType,
            Long fileSize,
            byte[] fileData,
            LocalDateTime updatedAt) {
        this.ownerType = ownerType;
        this.ownerId = ownerId;
        this.fileName = fileName;
        this.contentType = contentType;
        this.fileSize = fileSize;
        this.fileData = fileData;
        this.updatedAt = updatedAt;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getOwnerType() {
        return ownerType;
    }

    public void setOwnerType(String ownerType) {
        this.ownerType = ownerType;
    }

    public Integer getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(Integer ownerId) {
        this.ownerId = ownerId;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public void setFileSize(Long fileSize) {
        this.fileSize = fileSize;
    }

    public byte[] getFileData() {
        return fileData;
    }

    public void setFileData(byte[] fileData) {
        this.fileData = fileData;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
