package com.vms.service;

import com.vms.dto.DocumentRequest;
import com.vms.dto.DocumentResponse;
import com.vms.dto.PageResponse;
import com.vms.entity.DocumentType;
import com.vms.entity.ExpiryStatus;
import com.vms.entity.Vehicle;
import com.vms.entity.VehicleDocument;
import com.vms.exception.BusinessRuleException;
import com.vms.exception.InvalidRequestException;
import com.vms.exception.ResourceNotFoundException;
import com.vms.repository.DocumentSpecifications;
import com.vms.repository.VehicleDocumentRepository;
import com.vms.repository.VehicleRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business rules:
 * <ul>
 *   <li>The expiry date cannot be before the issue date.</li>
 *   <li>A document of type OTHER needs a title (the type alone says nothing).</li>
 *   <li>A document belongs to one vehicle for life; it cannot be moved to another.</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class DocumentService {

    private final VehicleDocumentRepository documents;
    private final VehicleRepository vehicles;
    private final ExpiryPolicy expiry;

    public DocumentService(VehicleDocumentRepository documents, VehicleRepository vehicles, ExpiryPolicy expiry) {
        this.documents = documents;
        this.vehicles = vehicles;
        this.expiry = expiry;
    }

    @Transactional
    public DocumentResponse create(DocumentRequest request) {
        Vehicle vehicle = vehicles.findById(request.vehicleId())
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle", request.vehicleId()));
        validate(request);
        VehicleDocument document = new VehicleDocument(vehicle, request.type());
        apply(document, request);
        return toResponse(documents.save(document));
    }

    public DocumentResponse get(Long id) {
        return toResponse(find(id));
    }

    public PageResponse<DocumentResponse> search(Long vehicleId, DocumentType type, ExpiryStatus expiryStatus,
            String text, Pageable pageable) {
        var spec = DocumentSpecifications.forVehicle(vehicleId)
                .and(DocumentSpecifications.hasType(type))
                .and(DocumentSpecifications.expiryStatus(expiryStatus, expiry.today(),
                        expiry.limit(expiry.warningDays())))
                .and(DocumentSpecifications.matchesText(text));
        return PageResponse.from(documents.findAll(spec, pageable), this::toResponse);
    }

    @Transactional
    public DocumentResponse update(Long id, DocumentRequest request) {
        VehicleDocument document = find(id);
        if (!document.getVehicle().getId().equals(request.vehicleId())) {
            throw new BusinessRuleException("A document cannot be moved to another vehicle. "
                    + "Delete it and add it to the other vehicle instead.");
        }
        validate(request);
        apply(document, request);
        return toResponse(documents.save(document));
    }

    @Transactional
    public void delete(Long id) {
        documents.delete(find(id));
    }

    private VehicleDocument find(Long id) {
        return documents.findById(id).orElseThrow(() -> new ResourceNotFoundException("Document", id));
    }

    private static void validate(DocumentRequest request) {
        if (request.type() == DocumentType.OTHER && Text.blankToNull(request.title()) == null) {
            throw new InvalidRequestException("title", "must not be blank for a document of type OTHER");
        }
        if (request.issueDate() != null && request.expiryDate() != null
                && request.expiryDate().isBefore(request.issueDate())) {
            throw new InvalidRequestException("expiryDate", "must not be before the issue date");
        }
    }

    private static void apply(VehicleDocument document, DocumentRequest request) {
        document.setType(request.type());
        document.setTitle(Text.blankToNull(request.title()));
        document.setDocumentNumber(Text.blankToNull(request.documentNumber()));
        document.setIssueDate(request.issueDate());
        document.setExpiryDate(request.expiryDate());
        document.setNotes(Text.blankToNull(request.notes()));
    }

    private DocumentResponse toResponse(VehicleDocument document) {
        return DocumentResponse.from(document, expiry.status(document.getExpiryDate()),
                expiry.daysRemaining(document.getExpiryDate()));
    }
}
