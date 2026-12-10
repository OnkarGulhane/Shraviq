package com.callos.platform.billing;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BillingAddonRepository extends JpaRepository<BillingAddonEntity, String> {

    List<BillingAddonEntity> findByActiveTrueOrderByMonthlyPricePaiseAsc();
}
