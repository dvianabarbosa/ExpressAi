package com.expressai.persistence.demorequest;

import org.springframework.data.jpa.repository.JpaRepository;

interface JpaDemoRequestRepository extends JpaRepository<DemoRequestJpaEntity, String> {}
