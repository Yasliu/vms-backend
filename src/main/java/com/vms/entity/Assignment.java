package com.vms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * A driver driving a vehicle from {@code assignedAt} until {@code unassignedAt} (null while active).
 *
 * <p>A vehicle can have only one active assignment and so can a driver. That is guaranteed by the database,
 * not just by service checks: {@code activeVehicleId} / {@code activeDriverId} hold the id while the
 * assignment is active and are null once it ends, and each carries a unique constraint (a unique column
 * allows any number of nulls, so ended assignments never clash).
 */
@Entity
@Table(name = "vehicle_assignments",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_assignments_active_vehicle", columnNames = "active_vehicle_id"),
                @UniqueConstraint(name = "uk_assignments_active_driver", columnNames = "active_driver_id")
        },
        indexes = {
                @Index(name = "idx_assignments_vehicle", columnList = "vehicle_id"),
                @Index(name = "idx_assignments_driver", columnList = "driver_id")
        })
public class Assignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vehicle_id", nullable = false)
    private Vehicle vehicle;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "driver_id", nullable = false)
    private Driver driver;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt;

    @Column(name = "unassigned_at")
    private Instant unassignedAt;

    @Column(length = 300)
    private String notes;

    @Column(name = "active_vehicle_id")
    private Long activeVehicleId;

    @Column(name = "active_driver_id")
    private Long activeDriverId;

    protected Assignment() {
    }

    public Assignment(Vehicle vehicle, Driver driver, Instant assignedAt, String notes) {
        this.vehicle = vehicle;
        this.driver = driver;
        this.assignedAt = assignedAt;
        this.notes = notes;
        this.activeVehicleId = vehicle.getId();
        this.activeDriverId = driver.getId();
    }

    public boolean isActive() {
        return unassignedAt == null;
    }

    public void end(Instant when) {
        this.unassignedAt = when;
        this.activeVehicleId = null;
        this.activeDriverId = null;
    }

    public Long getId() { return id; }
    public Vehicle getVehicle() { return vehicle; }
    public Driver getDriver() { return driver; }
    public Instant getAssignedAt() { return assignedAt; }
    public Instant getUnassignedAt() { return unassignedAt; }
    public String getNotes() { return notes; }
}
