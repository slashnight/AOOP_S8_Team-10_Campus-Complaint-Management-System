package com.campusresolve.repository;

import com.campusresolve.entity.ComplaintTicket;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ComplaintTicketRepository extends JpaRepository<ComplaintTicket, Long> {
    Optional<ComplaintTicket> findByTicketCode(String ticketCode);
    List<ComplaintTicket> findByReporterIdOrderByCreatedAtDesc(Long reporterId);
    List<ComplaintTicket> findAllByOrderByCreatedAtDesc();
    List<ComplaintTicket> findByCampusZoneOrderByCreatedAtDesc(String campusZone);
    long countByStatus(String status);
    long countByPriority(String priority);
}
