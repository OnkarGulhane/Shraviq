package com.callos.platform.calls;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PhoneNumberUtilsTest {

    @Test
    void normalizesCommonIndianAndInternationalFormatsToE164() {
        assertThat(PhoneNumberUtils.normalizeToE164("9876543210")).isEqualTo("+919876543210");
        assertThat(PhoneNumberUtils.normalizeToE164("098765 43210")).isEqualTo("+919876543210");
        assertThat(PhoneNumberUtils.normalizeToE164("91-98765-43210")).isEqualTo("+919876543210");
        assertThat(PhoneNumberUtils.normalizeToE164("+1 (415) 555-0199")).isEqualTo("+14155550199");
        assertThat(PhoneNumberUtils.normalizeToE164("unknown-caller")).isNull();
        assertThat(PhoneNumberUtils.normalizeToE164("123")).isNull();
    }

    @Test
    void masksMiddleDigitsWhilePreservingLastFour() {
        assertThat(PhoneNumberUtils.maskPhoneNumber("+919876543210")).isEqualTo("*********3210");
        assertThat(PhoneNumberUtils.maskPhoneNumber("9876543210")).isEqualTo("******3210");
        assertThat(PhoneNumberUtils.maskPhoneNumber("1234")).isEqualTo("***4");
        assertThat(PhoneNumberUtils.maskPhoneNumber(" ")).isEmpty();
    }
}
