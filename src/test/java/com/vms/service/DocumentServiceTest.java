package com.vms.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vms.dto.DocumentRequest;
import com.vms.dto.DocumentResponse;
import com.vms.entity.DocumentType;
import com.vms.entity.ExpiryStatus;
import com.vms.entity.Vehicle;
import com.vms.entity.VehicleDocument;
import com.vms.entity.VehicleStatus;
import com.vms.exception.BusinessRuleException;
import com.vms.exception.InvalidRequestException;
import com.vms.exception.ResourceNotFoundException;
import com.vms.repository.DocumentFileContentRepository;
import com.vms.repository.VehicleDocumentRepository;
import com.vms.repository.VehicleRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class DocumentServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 6, 1);

    @Mock
    VehicleDocumentRepository documents;

    @Mock
    DocumentFileContentRepository contents;

    @Mock
    VehicleRepository vehicles;

    Vehicle vehicle = new Vehicle("DHAKA 1", "Acme", "Van", "Ford", "Transit", VehicleStatus.ACTIVE);
    DocumentService service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(vehicle, "id", 1L);
        service = new DocumentService(documents, contents, vehicles, new ExpiryPolicy(CLOCK, 30, "UTC"));
    }

    private static DocumentRequest request(DocumentType type, String title, LocalDate issue, LocalDate expiry) {
        return new DocumentRequest(1L, type, title, "  POL-77 ", issue, expiry, "  ");
    }

    @Test
    void createsADocumentWithItsExpiryState() {
        when(vehicles.findById(1L)).thenReturn(Optional.of(vehicle));
        when(documents.save(any(VehicleDocument.class))).thenAnswer(inv -> inv.getArgument(0));

        DocumentResponse created = service.create(request(DocumentType.INSURANCE, null, TODAY.minusYears(1),
                TODAY.plusDays(10)));

        assertThat(created.documentNumber()).isEqualTo("POL-77");
        assertThat(created.notes()).isNull();
        assertThat(created.expiryStatus()).isEqualTo(ExpiryStatus.EXPIRING_SOON);
        assertThat(created.daysRemaining()).isEqualTo(10);
        assertThat(created.vehicleNumber()).isEqualTo("DHAKA 1");
    }

    @Test
    void aDocumentWithoutAnExpiryDateHasNoExpiry() {
        when(vehicles.findById(1L)).thenReturn(Optional.of(vehicle));
        when(documents.save(any(VehicleDocument.class))).thenAnswer(inv -> inv.getArgument(0));

        DocumentResponse created = service.create(request(DocumentType.REGISTRATION, null, null, null));

        assertThat(created.expiryStatus()).isEqualTo(ExpiryStatus.NO_EXPIRY);
        assertThat(created.daysRemaining()).isNull();
    }

    @Test
    void unknownVehicleIsNotFound() {
        when(vehicles.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(request(DocumentType.INSURANCE, null, null, null)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void expiryBeforeIssueIsRejectedOnTheExpiryField() {
        when(vehicles.findById(1L)).thenReturn(Optional.of(vehicle));

        assertThatThrownBy(() -> service.create(request(DocumentType.INSURANCE, null, TODAY, TODAY.minusDays(1))))
                .isInstanceOf(InvalidRequestException.class)
                .extracting("field").isEqualTo("expiryDate");
        verify(documents, never()).save(any());
    }

    @Test
    void typeOtherNeedsATitle() {
        when(vehicles.findById(1L)).thenReturn(Optional.of(vehicle));

        assertThatThrownBy(() -> service.create(request(DocumentType.OTHER, "   ", null, null)))
                .isInstanceOf(InvalidRequestException.class)
                .extracting("field").isEqualTo("title");
    }

    @Test
    void aDocumentCannotBeMovedToAnotherVehicle() {
        VehicleDocument existing = new VehicleDocument(vehicle, DocumentType.INSURANCE);
        when(documents.findById(4L)).thenReturn(Optional.of(existing));
        DocumentRequest other = new DocumentRequest(99L, DocumentType.INSURANCE, null, null, null, null, null);

        assertThatThrownBy(() -> service.update(4L, other)).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("another vehicle");
    }
}
