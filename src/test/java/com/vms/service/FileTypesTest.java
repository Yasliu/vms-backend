package com.vms.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Uploaded file types")
class FileTypesTest {

    static final byte[] PDF = "%PDF-1.7\n1 0 obj\n".getBytes(StandardCharsets.US_ASCII);
    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13};
    static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16};

    @Test
    void recognisesPdfPngAndJpegByTheirFirstBytes() {
        assertThat(FileTypes.detect(PDF)).hasValueSatisfying(d -> assertThat(d.contentType()).isEqualTo("application/pdf"));
        assertThat(FileTypes.detect(PNG)).hasValueSatisfying(d -> assertThat(d.contentType()).isEqualTo("image/png"));
        assertThat(FileTypes.detect(JPEG)).hasValueSatisfying(d -> assertThat(d.extension()).isEqualTo("jpg"));
    }

    @Test
    void everythingElseIsRejected() {
        assertThat(FileTypes.detect("<html><script>alert(1)</script>".getBytes(StandardCharsets.UTF_8))).isEmpty();
        assertThat(FileTypes.detect("MZ\u0090\u0000".getBytes(StandardCharsets.ISO_8859_1))).isEmpty();
        assertThat(FileTypes.detect("GIF89a".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(FileTypes.detect(new byte[0])).isEmpty();
        assertThat(FileTypes.detect(new byte[] {'%', 'P'})).as("too short to be a PDF").isEmpty();
        assertThat(FileTypes.detect("%PDF".getBytes(StandardCharsets.US_ASCII))).as("needs the dash too").isEmpty();
    }

    @Test
    void namesAreMadeSafeAndAlwaysEndWithTheRealExtension() {
        assertThat(FileTypes.safeName("insurance 2026.pdf", "pdf")).isEqualTo("insurance 2026.pdf");
        assertThat(FileTypes.safeName("../../etc/passwd", "pdf")).isEqualTo("passwd.pdf");
        assertThat(FileTypes.safeName("C:\\Users\\me\\scan.PNG", "png")).isEqualTo("scan.png");
        assertThat(FileTypes.safeName("evil.exe", "pdf")).as("a false extension is replaced").isEqualTo("evil.pdf");
        assertThat(FileTypes.safeName("a\"b<c>.pdf", "pdf")).isEqualTo("abc.pdf");
        assertThat(FileTypes.safeName("line\nbreak.pdf", "pdf")).isEqualTo("linebreak.pdf");
        assertThat(FileTypes.safeName(null, "jpg")).isEqualTo("document.jpg");
        assertThat(FileTypes.safeName("   .pdf", "pdf")).isEqualTo("document.pdf");
        assertThat(FileTypes.safeName("x".repeat(400) + ".pdf", "pdf")).hasSize(124);
    }
}
