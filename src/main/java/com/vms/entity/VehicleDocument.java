package com.vms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** A record about a vehicle document (insurance, registration, ...) with an optional expiry date. */
@Entity
@Table(name = "vehicle_documents", indexes = {
        @Index(name = "idx_vehicle_documents_vehicle", columnList = "vehicle_id"),
        @Index(name = "idx_vehicle_documents_expiry", columnList = "expiry_date")
})
public class VehicleDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vehicle_id", nullable = false)
    private Vehicle vehicle;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DocumentType type;

    @Column(length = 100)
    private String title;

    @Column(name = "document_number", length = 60)
    private String documentNumber;

    @Column(name = "issue_date")
    private LocalDate issueDate;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    @Column(length = 500)
    private String notes;

    @Column(name = "file_name", length = 150)
    private String fileName;

    @Column(name = "file_content_type", length = 100)
    private String fileContentType;

    @Column(name = "file_size")
    private Long fileSize;

    protected VehicleDocument() {
    }

    public VehicleDocument(Vehicle vehicle, DocumentType type) {
        this.vehicle = vehicle;
        this.type = type;
    }

    public Long getId() { return id; }
    public Vehicle getVehicle() { return vehicle; }
    public DocumentType getType() { return type; }
    public void setType(DocumentType type) { this.type = type; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDocumentNumber() { return documentNumber; }
    public void setDocumentNumber(String documentNumber) { this.documentNumber = documentNumber; }
    public LocalDate getIssueDate() { return issueDate; }
    public void setIssueDate(LocalDate issueDate) { this.issueDate = issueDate; }
    public LocalDate getExpiryDate() { return expiryDate; }
    public void setExpiryDate(LocalDate expiryDate) { this.expiryDate = expiryDate; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public boolean hasFile() { return fileName != null; }
    public String getFileName() { return fileName; }
    public String getFileContentType() { return fileContentType; }
    public Long getFileSize() { return fileSize; }

    public void setFile(String name, String contentType, long size) {
        this.fileName = name;
        this.fileContentType = contentType;
        this.fileSize = size;
    }

    public void clearFile() {
        this.fileName = null;
        this.fileContentType = null;
        this.fileSize = null;
    }
}
