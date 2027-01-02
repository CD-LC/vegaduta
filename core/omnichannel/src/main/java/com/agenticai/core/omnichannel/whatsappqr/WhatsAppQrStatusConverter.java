package com.agenticai.core.omnichannel.whatsappqr;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Reads {@code whatsapp_qr_connection.status}, including the names used before this package was
 * rebuilt. A plain enum mapping throws on those rows, which broke both the receive loop and the
 * console's status page for every tenant that still had one.
 *
 * <ul>
 *   <li>{@code PENDING}: a QR was shown but never scanned. That code expired long ago, so the row
 *       reads as DISCONNECTED and the tenant starts a fresh pairing.
 *   <li>{@code CONNECTED}: the phone was linked, which is now called ACTIVE.
 * </ul>
 *
 * <p>Only current names are ever written, so old rows disappear as they are updated.
 */
@Converter
public class WhatsAppQrStatusConverter implements AttributeConverter<WhatsAppQrStatus, String> {

    @Override
    public String convertToDatabaseColumn(WhatsAppQrStatus status) {
        return status == null ? null : status.name();
    }

    @Override
    public WhatsAppQrStatus convertToEntityAttribute(String stored) {
        if (stored == null) {
            return null;
        }
        return switch (stored) {
            case "PENDING" -> WhatsAppQrStatus.DISCONNECTED;
            case "CONNECTED" -> WhatsAppQrStatus.ACTIVE;
            default -> WhatsAppQrStatus.valueOf(stored);
        };
    }
}
