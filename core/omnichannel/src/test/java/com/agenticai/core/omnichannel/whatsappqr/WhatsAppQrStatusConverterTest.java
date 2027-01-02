package com.agenticai.core.omnichannel.whatsappqr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.Convert;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Rows written before the package was rebuilt must stay readable. */
class WhatsAppQrStatusConverterTest {

    private final WhatsAppQrStatusConverter converter = new WhatsAppQrStatusConverter();

    @Test
    void legacyNamesMapToCurrentStates() {
        assertThat(converter.convertToEntityAttribute("PENDING"))
                .isEqualTo(WhatsAppQrStatus.DISCONNECTED);
        assertThat(converter.convertToEntityAttribute("CONNECTED"))
                .isEqualTo(WhatsAppQrStatus.ACTIVE);
    }

    @ParameterizedTest
    @EnumSource(WhatsAppQrStatus.class)
    void currentNamesRoundTrip(WhatsAppQrStatus status) {
        assertThat(converter.convertToEntityAttribute(converter.convertToDatabaseColumn(status)))
                .isEqualTo(status);
    }

    @Test
    void nullStaysNullAndUnknownNamesStillFail() {
        assertThat(converter.convertToEntityAttribute(null)).isNull();
        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThatThrownBy(() -> converter.convertToEntityAttribute("BOGUS"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theEntityUsesTheConverter() throws Exception {
        Convert convert =
                WhatsAppQrConnection.class.getDeclaredField("status").getAnnotation(Convert.class);
        assertThat(convert).isNotNull();
        assertThat(convert.converter()).isEqualTo(WhatsAppQrStatusConverter.class);
    }
}
