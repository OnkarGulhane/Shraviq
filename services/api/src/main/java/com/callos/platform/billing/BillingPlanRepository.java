package com.callos.platform.billing;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BillingPlanRepository extends JpaRepository<BillingPlanEntity, String> {

    List<BillingPlanEntity> findByActiveTrueOrderBySortOrderAsc();
}
