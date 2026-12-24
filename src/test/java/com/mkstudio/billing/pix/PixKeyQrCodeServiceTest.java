package com.mkstudio.billing.pix;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.mkstudio.portal.PixBrCodeGenerator;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PixKeyQrCodeServiceTest {

    @Mock
    private StudioPixSettingsRepository settingsRepository;

    @Test
    void returnsDefaultsWhenUnconfiguredAndGeneratesValidEmvAndSvg() {
        when(settingsRepository.findById(StudioPixSettings.SINGLETON_ID)).thenReturn(Optional.empty());
        PixKeyQrCodeService service = new PixKeyQrCodeService(
                settingsRepository,
                "contato@mkstudio.com.br",
                "EMAIL",
                "MK STUDIO PERSONAL",
                "PIRACAIA",
                "Envie o comprovante."
        );

        StudioPixSettingsResponse settings = service.getSettings();
        assertThat(settings.pixKey()).isEqualTo("contato@mkstudio.com.br");
        assertThat(settings.pixKeyType()).isEqualTo("EMAIL");

        PixCodeResult code = service.generateForPayment(UUID.randomUUID(), 45000);
        assertThat(code.txid()).startsWith("MK");
        assertThat(code.copyPastePayload()).startsWith("000201");
        assertThat(code.copyPastePayload()).contains("br.gov.bcb.pix");
        assertThat(code.copyPastePayload()).contains("contato@mkstudio.com.br");
        assertThat(code.copyPastePayload()).contains("5406450.00");

        String body = code.copyPastePayload().substring(0, code.copyPastePayload().length() - 4);
        String crc = code.copyPastePayload().substring(code.copyPastePayload().length() - 4);
        assertThat(crc).isEqualTo(PixBrCodeGenerator.crc16Ccitt(body));
        assertThat(code.qrCodeDataUrl()).startsWith("data:image/svg+xml;base64,");
    }

    @Test
    void updatesAndUsesSavedStudioPixSettings() {
        StudioPixSettings saved = new StudioPixSettings();
        saved.setId(StudioPixSettings.SINGLETON_ID);
        saved.setPixKey("11999998888");
        saved.setPixKeyType("PHONE");
        saved.setRecipientName("STUDIO MK");
        saved.setCity("PIRACAIA");
        saved.setInstructions("Pix no telefone.");

        when(settingsRepository.findById(StudioPixSettings.SINGLETON_ID))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(saved));
        when(settingsRepository.save(any(StudioPixSettings.class))).thenReturn(saved);

        PixKeyQrCodeService service = new PixKeyQrCodeService(
                settingsRepository,
                "default@mkstudio.com.br",
                "EMAIL",
                "MK STUDIO",
                "PIRACAIA",
                ""
        );

        StudioPixSettingsResponse updated = service.updateSettings(new StudioPixSettingsRequest(
                " 11999998888 ",
                "phone",
                " STUDIO MK ",
                " PIRACAIA ",
                " Pix no telefone. "
        ));
        assertThat(updated.pixKey()).isEqualTo("11999998888");
        assertThat(updated.pixKeyType()).isEqualTo("PHONE");

        PixCodeResult code = service.generateForPayment(UUID.randomUUID(), 38000);
        assertThat(code.copyPastePayload()).contains("11999998888");
        assertThat(code.copyPastePayload()).contains("5406380.00");
    }
}
