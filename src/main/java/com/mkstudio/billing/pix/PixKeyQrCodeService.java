package com.mkstudio.billing.pix;

import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.portal.PixBrCodeGenerator;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gera QR Code Pix estático e Copia e Cola (EMVCo / BACEN) diretamente a partir da chave Pix do estúdio,
 * sem integração com gateways externos nem webhooks.
 */
@Service
public class PixKeyQrCodeService {

    private final StudioPixSettingsRepository settingsRepository;
    private final String defaultPixKey;
    private final String defaultPixKeyType;
    private final String defaultRecipientName;
    private final String defaultCity;
    private final String defaultInstructions;

    @Autowired
    public PixKeyQrCodeService(
            StudioPixSettingsRepository settingsRepository,
            @Value("${app.portal.pix.key:pix@mkstudio.com.br}") String defaultPixKey,
            @Value("${app.portal.pix.key-type:EMAIL}") String defaultPixKeyType,
            @Value("${app.portal.pix.recipient-name:MK STUDIO PERSONAL TRAINING}") String defaultRecipientName,
            @Value("${app.portal.pix.city:PIRACAIA}") String defaultCity,
            @Value("${app.portal.pix.instructions:Após realizar o Pix, envie o comprovante ao estúdio para confirmação.}") String defaultInstructions
    ) {
        this.settingsRepository = settingsRepository;
        this.defaultPixKey = defaultPixKey == null ? "" : defaultPixKey.trim();
        this.defaultPixKeyType = defaultPixKeyType == null ? "EMAIL" : defaultPixKeyType.trim().toUpperCase(Locale.ROOT);
        this.defaultRecipientName = defaultRecipientName == null ? "MK STUDIO PERSONAL TRAINING" : defaultRecipientName.trim();
        this.defaultCity = defaultCity == null ? "PIRACAIA" : defaultCity.trim();
        this.defaultInstructions = defaultInstructions == null ? "" : defaultInstructions.trim();
    }

    public static PixKeyQrCodeService localFallback() {
        return new PixKeyQrCodeService(
                null,
                "pix@mkstudio.com.br",
                "EMAIL",
                "MK STUDIO PERSONAL TRAINING",
                "PIRACAIA",
                "Após realizar o Pix, envie o comprovante ao estúdio para confirmação."
        );
    }

    @Transactional(readOnly = true)
    public StudioPixSettingsResponse getSettings() {
        if (settingsRepository != null) {
            return settingsRepository.findById(StudioPixSettings.SINGLETON_ID)
                    .map(s -> new StudioPixSettingsResponse(
                            s.getPixKey(),
                            s.getPixKeyType(),
                            s.getRecipientName(),
                            s.getCity(),
                            s.getInstructions() == null ? "" : s.getInstructions()
                    ))
                    .orElseGet(this::defaults);
        }
        return defaults();
    }

    @Transactional
    public StudioPixSettingsResponse updateSettings(StudioPixSettingsRequest request) {
        if (settingsRepository == null) {
            throw new IllegalStateException("Repositório de configuração Pix indisponível.");
        }
        StudioPixSettings settings = settingsRepository.findById(StudioPixSettings.SINGLETON_ID)
                .orElseGet(StudioPixSettings::new);
        settings.setId(StudioPixSettings.SINGLETON_ID);
        settings.setPixKey(request.pixKey().trim());
        settings.setPixKeyType(request.pixKeyType().trim().toUpperCase(Locale.ROOT));
        settings.setRecipientName(request.recipientName().trim());
        settings.setCity(request.city().trim());
        settings.setInstructions(NormalizationUtils.trimToNull(request.instructions()));

        StudioPixSettings saved = settingsRepository.save(settings);
        return new StudioPixSettingsResponse(
                saved.getPixKey(),
                saved.getPixKeyType(),
                saved.getRecipientName(),
                saved.getCity(),
                saved.getInstructions() == null ? "" : saved.getInstructions()
        );
    }

    @Transactional(readOnly = true)
    public PixCodeResult generateForPayment(UUID paymentId, int amountCents) {
        StudioPixSettingsResponse settings = getSettings();
        String idCompact = paymentId != null
                ? paymentId.toString().replace("-", "").toUpperCase(Locale.ROOT)
                : UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);
        String txid = "MK" + idCompact.substring(0, Math.min(12, idCompact.length()))
                + Long.toString(Instant.now().toEpochMilli() % 1_000_000L, 36).toUpperCase(Locale.ROOT);
        if (txid.length() > 25) {
            txid = txid.substring(0, 25);
        }

        String effectiveKey = settings.pixKey().isBlank() ? "pix@mkstudio.com.br" : settings.pixKey();
        String payload = PixBrCodeGenerator.generate(
                effectiveKey,
                settings.recipientName(),
                settings.city(),
                amountCents,
                txid
        );
        String qrDataUrl = PixQrCodeRenderer.toSvgDataUrl(payload);
        return new PixCodeResult(txid, payload, qrDataUrl);
    }

    private StudioPixSettingsResponse defaults() {
        return new StudioPixSettingsResponse(
                defaultPixKey,
                defaultPixKeyType,
                defaultRecipientName,
                defaultCity,
                defaultInstructions
        );
    }
}
