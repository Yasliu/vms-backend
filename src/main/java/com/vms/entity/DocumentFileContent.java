package com.vms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.type.SqlTypes;

/**
 * The bytes of a document's file, kept apart from {@link VehicleDocument} so listing documents never
 * loads them. The database deletes this row with its document (ON DELETE CASCADE).
 */
@Entity
@Table(name = "vehicle_document_files")
public class DocumentFileContent {

    /** Largest file accepted, in bytes. */
    public static final int MAX_BYTES = 5 * 1024 * 1024;

    @Id
    private Long id;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    @JoinColumn(name = "document_id")
    private VehicleDocument document;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(nullable = false, length = MAX_BYTES)
    private byte[] data;

    protected DocumentFileContent() {
    }

    public DocumentFileContent(VehicleDocument document, byte[] data) {
        this.document = document;
        this.data = data;
    }

    public Long getId() { return id; }
    public byte[] getData() { return data; }
    public void setData(byte[] data) { this.data = data; }
}
