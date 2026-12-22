package com.dakprep.source;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SourceDocumentRepository extends JpaRepository<SourceDocument, Long> {

    Optional<SourceDocument> findBySha256Hash(String sha256Hash);

    boolean existsBySha256Hash(String sha256Hash);
}
