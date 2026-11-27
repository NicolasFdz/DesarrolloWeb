package mx.edu.backendacademico.repository.jpa;

import org.springframework.data.jpa.repository.JpaRepository;

public interface IdempotencyRequestRepository extends JpaRepository<IdempotencyRequestEntity, String> { }
