package com.expressai.persistence.bot;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface JpaBotRepository extends JpaRepository<BotJpaEntity, String> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT b FROM BotJpaEntity b WHERE b.id = :id")
  Optional<BotJpaEntity> lockById(@Param("id") String id);

  @Query(value = "SELECT id FROM users WHERE id=:owner FOR UPDATE", nativeQuery = true)
  String lockOwner(@Param("owner") String owner);

  List<BotJpaEntity> findByUserId(String userId);

  Optional<BotJpaEntity> findByWhatsappPhoneNumberId(String whatsappPhoneNumberId);

  Optional<BotJpaEntity> findByWhatsappNumber(String whatsappNumber);

  // Coexistence bots are registered for the Cloud API by the Embedded Signup device-link, so they
  // must never go through the 2FA-PIN /register flow — exclude them explicitly (belt-and-suspenders
  // on top of the StatusNot(CONNECTED) filter, since onboarding flips them to CONNECTED anyway).
  List<BotJpaEntity>
      findByWhatsappPhoneNumberIdIsNotNullAndWhatsappRegisterPinIsNullAndCoexistenceFalseAndStatusNot(
          com.expressai.domain.enums.BotStatus status);

  List<BotJpaEntity> findByWhatsappBusinessAccountId(String whatsappBusinessAccountId);

  List<BotJpaEntity> findByStatusAndWhatsappPhoneNumberIdIsNotNull(
      com.expressai.domain.enums.BotStatus status);

  List<BotJpaEntity> findByDailyReminderEnabledTrue();

  List<BotJpaEntity> findByBatchPreorderEnabledTrue();

  // Native: capabilities is a jsonb string array; @> is Postgres jsonb containment.
  @Query(
      value = "SELECT * FROM bots"
          + " WHERE capabilities @> jsonb_build_array(cast(:capability AS text))",
      nativeQuery = true)
  List<BotJpaEntity> findByCapability(@Param("capability") String capability);

  Optional<BotJpaEntity> findByInstagramUserId(String instagramUserId);

  List<BotJpaEntity> findByInstagramUserIdIsNotNull();

  List<BotJpaEntity>
      findTop20ByWebsiteKnowledgeStatusAndWebsiteFetchRequestedAtBeforeOrderByWebsiteFetchRequestedAtAsc(
          String status, java.time.Instant cutoff);

  List<BotJpaEntity>
      findTop20ByVoicemailStatusInAndVoicemailRequestedAtBeforeOrderByVoicemailRequestedAtAsc(
          java.util.Collection<String> statuses, java.time.Instant cutoff);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("UPDATE BotJpaEntity b SET b.adminPhone = null, b.adminPhoneVerifiedAt = null "
      + "WHERE b.id = :id AND b.userId = :owner AND b.adminPhone = :phone "
      + "AND b.adminPhoneVerifiedAt = :verified")
  int clearAdminPhone(@Param("id") String id, @Param("owner") String owner,
      @Param("phone") String phone, @Param("verified") java.time.Instant verified);
}
