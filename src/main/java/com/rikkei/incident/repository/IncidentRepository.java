package com.rikkei.incident.repository;

import com.rikkei.incident.entity.IncidentReport;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentRepository extends JpaRepository<IncidentReport, Long> {
}
