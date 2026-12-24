package com.mkstudio.billing.pix;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

/**
 * Renderiza um payload Pix Copia e Cola em QR Code SVG compacto em Base64 ({@code data:image/svg+xml;base64,...}).
 */
public final class PixQrCodeRenderer {

    private static final int QUIET_ZONE = 2;

    private PixQrCodeRenderer() {
    }

    public static String toSvgDataUrl(String payload) {
        if (payload == null || payload.isBlank()) {
            return null;
        }
        try {
            QRCodeWriter writer = new QRCodeWriter();
            Map<EncodeHintType, Object> hints = Map.of(
                    EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                    EncodeHintType.MARGIN, QUIET_ZONE,
                    EncodeHintType.CHARACTER_SET, "UTF-8"
            );
            BitMatrix matrix = writer.encode(payload, BarcodeFormat.QR_CODE, 0, 0, hints);
            int width = matrix.getWidth();
            int height = matrix.getHeight();

            StringBuilder path = new StringBuilder();
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (matrix.get(x, y)) {
                        path.append('M').append(x).append(',').append(y).append("h1v1h-1z");
                    }
                }
            }

            String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 "
                    + width + " " + height
                    + "\" shape-rendering=\"crispEdges\" role=\"img\" aria-label=\"QR Code Pix\">"
                    + "<rect width=\"100%\" height=\"100%\" fill=\"#FFFFFF\"/>"
                    + "<path d=\"" + path + "\" fill=\"#0A0A0A\"/>"
                    + "</svg>";

            String base64 = Base64.getEncoder().encodeToString(svg.getBytes(StandardCharsets.UTF_8));
            return "data:image/svg+xml;base64," + base64;
        } catch (WriterException ex) {
            throw new IllegalStateException("Falha ao renderizar QR Code Pix.", ex);
        }
    }
}
