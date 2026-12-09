package com.callos.platform.organization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.callos.platform.api.v1.error.ApiException;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class OrganizationSettingsValidatorTest {

    private final OrganizationSettingsValidator validator = new OrganizationSettingsValidator();

    @Test
    void validatesTimezoneAndRejectsInvalidValues() {
        validator.validateTimezone("Asia/Kolkata");
        validator.validateTimezone("UTC");

        assertThatThrownBy(() -> validator.validateTimezone("Mars/Olympus"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_TIMEZONE"));
    }

    @Test
    void validatesAndNormalizesWebsiteGstinPostalCodeAndCurrency() {
        assertThat(validator.normalizeAndValidateWebsite(" https://example.com "))
                .isEqualTo("https://example.com");
        assertThat(validator.normalizeAndValidateWebsite("   ")).isNull();
        assertThatThrownBy(() -> validator.normalizeAndValidateWebsite("javascript:alert(1)"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_WEBSITE"));

        assertThat(validator.normalizeAndValidateGstin(" 27aabcu9603r1zm "))
                .isEqualTo("27AABCU9603R1ZM");
        assertThatThrownBy(() -> validator.normalizeAndValidateGstin("INVALID-GST"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_TAX_ID"));

        assertThat(validator.normalizeAndValidatePostalCode("411001")).isEqualTo("411001");
        assertThatThrownBy(() -> validator.normalizeAndValidatePostalCode("1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_POSTAL_CODE"));

        assertThat(validator.normalizeAndValidateCurrency(" inr ")).isEqualTo("INR");
        assertThatThrownBy(() -> validator.normalizeAndValidateCurrency("12A"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_CURRENCY"));
    }

    @Test
    void validatesWorkingHoursAndBreakDuration() {
        validator.validateWorkingHours(LocalTime.of(9, 30), LocalTime.of(18, 30), 60);

        assertThatThrownBy(() -> validator.validateWorkingHours(LocalTime.of(18, 0), LocalTime.of(9, 0), 30))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_WORKING_HOURS"));

        assertThatThrownBy(() -> validator.validateWorkingHours(LocalTime.of(9, 0), LocalTime.of(10, 0), 60))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_BREAK_DURATION"));
    }
}
