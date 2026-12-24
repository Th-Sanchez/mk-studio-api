package com.mkstudio.billing.pix;

public record PixCodeResult(
        String txid,
        String copyPastePayload,
        String qrCodeDataUrl
) {
}
