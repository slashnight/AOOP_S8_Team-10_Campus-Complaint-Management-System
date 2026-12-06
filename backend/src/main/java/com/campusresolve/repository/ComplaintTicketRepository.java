package com.campusresolve.repository;

import com.campusresolve.entity.ComplaintTicket;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ComplaintTicketRepository extends JpaRepository<ComplaintTicket, Long> {
    Optional<ComplaintTicket> findByTicketCode(String ticketCode);
    List<ComplaintTicket> findByReporterIdOrderByCreatedAtDesc(Long reporterId);
    List<ComplaintTicket> findAllByOrderByCreatedAtDesc();
    List<ComplaintTicket> findByCampusZoneOrderByCreatedAtDesc(String campusZone);
    long countByStatus(String status);
    long countByPriority(String priority);

    @Query("SELECT COUNT(c) FROM ComplaintTicket c WHERE c.technician.id = :techId AND c.status <> :status")
    long countByTechnicianIdAndStatusNot(@Param("techId") Long technicianId, @Param("status") String status);
}
