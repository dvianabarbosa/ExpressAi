package com.expressai.persistence.asset;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaDocumentMetadataRepository extends JpaRepository<DocumentMetadataJpaEntity, String> {

  List<DocumentMetadataJpaEntity> findByBotAssetIdIn(Collection<String> botAssetIds);

  /** PDF rows whose extracted text is empty — drives the one-time backfill that retroactively
   *  text-extracts oversized PDFs that slipped through before the page-limit fix landed. */
  List<DocumentMetadataJpaEntity> findByContentTypeAndExtractedText(
      String contentType, String extractedText);
}
