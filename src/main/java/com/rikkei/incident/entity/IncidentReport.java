package com.rikkei.incident.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "incident_reports")
public class IncidentReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_code", nullable = false, length = 50)
    private String orderCode;

    @Column(name = "license_plate", nullable = false, length = 20)
    private String licensePlate;

    @Column(name = "incident_type", nullable = false, length = 50)
    private String incidentType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Urgency urgency;

    protected IncidentReport() {
    }

    public IncidentReport(String orderCode, String licensePlate, String incidentType, Urgency urgency) {
        this.orderCode = orderCode;
        this.licensePlate = licensePlate;
        this.incidentType = incidentType;
        this.urgency = urgency;
    }

    public Long getId() {
        return id;
    }

    public String getOrderCode() {
        return orderCode;
    }

    public String getLicensePlate() {
        return licensePlate;
    }

    public String getIncidentType() {
        return incidentType;
    }

    public Urgency getUrgency() {
        return urgency;
    }

    public enum Urgency {
        LOW, MEDIUM, HIGH, CRITICAL
    }
}
