package com.vms.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vms.entity.DocumentFileContent;
import com.vms.repository.DocumentFileContentRepository;
import com.vms.support.FleetApiTestBase;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

class DocumentFileApiIntegrationTest extends FleetApiTestBase {

    private static final byte[] PDF = "%PDF-1.7\nhello fleet\n%%EOF".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 9, 9, 9};

    @Autowired
    DocumentFileContentRepository contents;

    private long document(long vehicleId) throws Exception {
        return idOf(postJson("/api/v1/documents", "{\"vehicleId\":" + vehicleId + ",\"type\":\"INSURANCE\"}")
                .andExpect(status().isCreated()));
    }

    private ResultActions upload(long documentId, String name, String claimedType, byte[] bytes) throws Exception {
        return mvc.perform(multipart("/api/v1/documents/" + documentId + "/file")
                .file(new MockMultipartFile("file", name, claimedType, bytes)));
    }

    @Test
    void aNewDocumentHasNoFile() throws Exception {
        long id = document(newVehicle("AAA 1"));

        getJson("/api/v1/documents/" + id).andExpect(jsonPath("$.hasFile", is(false)))
                .andExpect(jsonPath("$.fileName", nullValue()));
        getJson("/api/v1/documents/" + id + "/file").andExpect(status().isNotFound());
    }

    @Test
    void uploadedPdfPngAndJpegAreStoredAndComeBackByteForByte() throws Exception {
        long vehicle = newVehicle("AAA 1");
        byte[][] files = {PDF, PNG, JPEG};
        String[] types = {"application/pdf", "image/png", "image/jpeg"};
        String[] names = {"insurance.pdf", "tax.png", "fitness.jpg"};
        for (int i = 0; i < files.length; i++) {
            long id = document(vehicle);

            upload(id, names[i], types[i], files[i]).andExpect(status().isOk())
                    .andExpect(jsonPath("$.hasFile", is(true)))
                    .andExpect(jsonPath("$.fileName", is(names[i])))
                    .andExpect(jsonPath("$.fileContentType", is(types[i])))
                    .andExpect(jsonPath("$.fileSize", is(files[i].length)));

            byte[] back = getJson("/api/v1/documents/" + id + "/file").andExpect(status().isOk())
                    .andExpect(content().contentType(types[i]))
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string("Content-Disposition", containsString("inline")))
                    .andExpect(header().string("Cache-Control", containsString("no-store")))
                    .andReturn().getResponse().getContentAsByteArray();
            assertThat(back).isEqualTo(files[i]);
        }
    }

    @Test
    void downloadModeSendsAnAttachment() throws Exception {
        long id = document(newVehicle("AAA 1"));
        upload(id, "policy.pdf", "application/pdf", PDF).andExpect(status().isOk());

        getJson("/api/v1/documents/" + id + "/file?download=true")
                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                .andExpect(header().string("Content-Disposition", containsString("policy.pdf")));
    }

    @Test
    void theRealContentDecidesNotTheNameOrClaimedType() throws Exception {
        long id = document(newVehicle("AAA 1"));

        upload(id, "nice.pdf", "application/pdf", "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field", is("file")))
                .andExpect(jsonPath("$.errors[0].message", is("must be a PDF, PNG or JPEG file")));
        upload(id, "run.exe", "application/octet-stream", new byte[] {'M', 'Z', 0, 0})
                .andExpect(status().isBadRequest());
        getJson("/api/v1/documents/" + id).andExpect(jsonPath("$.hasFile", is(false)));
        assertThat(contents.count()).isZero();

        upload(id, "scan.exe", "text/plain", PNG).andExpect(status().isOk())
                .andExpect(jsonPath("$.fileName", is("scan.png")))
                .andExpect(jsonPath("$.fileContentType", is("image/png")));
    }

    @Test
    void anEmptyFileOrAMissingPartIsRejected() throws Exception {
        long id = document(newVehicle("AAA 1"));

        upload(id, "empty.pdf", "application/pdf", new byte[0]).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message", is("must not be empty")));
        mvc.perform(multipart("/api/v1/documents/" + id + "/file")).andExpect(status().isBadRequest());
    }

    @Test
    void aFileOverFiveMegabytesIsRefusedWith413AndNothingIsStored() throws Exception {
        long id = document(newVehicle("AAA 1"));
        byte[] big = Arrays.copyOf(PDF, DocumentFileContent.MAX_BYTES + 1);

        upload(id, "big.pdf", "application/pdf", big).andExpect(status().isContentTooLarge());
        getJson("/api/v1/documents/" + id).andExpect(jsonPath("$.hasFile", is(false)));

        byte[] exactly = Arrays.copyOf(PDF, DocumentFileContent.MAX_BYTES);
        upload(id, "limit.pdf", "application/pdf", exactly).andExpect(status().isOk());
    }

    @Test
    void uploadingAgainReplacesTheFile() throws Exception {
        long id = document(newVehicle("AAA 1"));
        upload(id, "old.pdf", "application/pdf", PDF).andExpect(status().isOk());

        upload(id, "new.png", "image/png", PNG).andExpect(status().isOk())
                .andExpect(jsonPath("$.fileName", is("new.png")));

        assertThat(contents.count()).isEqualTo(1);
        assertThat(getJson("/api/v1/documents/" + id + "/file").andReturn().getResponse().getContentAsByteArray())
                .isEqualTo(PNG);
    }

    @Test
    void theFileCanBeRemovedWithoutRemovingTheDocument() throws Exception {
        long id = document(newVehicle("AAA 1"));
        upload(id, "a.pdf", "application/pdf", PDF).andExpect(status().isOk());

        deleteJson("/api/v1/documents/" + id + "/file").andExpect(status().isNoContent());

        getJson("/api/v1/documents/" + id).andExpect(status().isOk()).andExpect(jsonPath("$.hasFile", is(false)));
        getJson("/api/v1/documents/" + id + "/file").andExpect(status().isNotFound());
        deleteJson("/api/v1/documents/" + id + "/file").andExpect(status().isNotFound());
        assertThat(contents.count()).isZero();
    }

    @Test
    void unknownDocumentsAreNotFoundForEveryFileCall() throws Exception {
        upload(999999, "a.pdf", "application/pdf", PDF).andExpect(status().isNotFound());
        getJson("/api/v1/documents/999999/file").andExpect(status().isNotFound());
        deleteJson("/api/v1/documents/999999/file").andExpect(status().isNotFound());
    }

    @Test
    void theListShowsWhichDocumentsHaveFilesWithoutLoadingThem() throws Exception {
        long vehicle = newVehicle("AAA 1");
        long withFile = document(vehicle);
        document(vehicle);
        upload(withFile, "a.pdf", "application/pdf", PDF).andExpect(status().isOk());

        getJson("/api/v1/documents?vehicleId=" + vehicle + "&sort=id,asc").andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].hasFile", is(true)))
                .andExpect(jsonPath("$.content[0].fileName", is("a.pdf")))
                .andExpect(jsonPath("$.content[1].hasFile", is(false)));
    }

    @Test
    void editingADocumentKeepsItsFile() throws Exception {
        long vehicle = newVehicle("AAA 1");
        long id = document(vehicle);
        upload(id, "a.pdf", "application/pdf", PDF).andExpect(status().isOk());

        putJson("/api/v1/documents/" + id, "{\"vehicleId\":" + vehicle + ",\"type\":\"INSURANCE\",\"documentNumber\":\"P-9\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentNumber", is("P-9")))
                .andExpect(jsonPath("$.hasFile", is(true)))
                .andExpect(jsonPath("$.fileName", is("a.pdf")));
    }

    @Test
    void deletingADocumentOrItsVehicleDeletesTheFileToo() throws Exception {
        long vehicle = newVehicle("AAA 1");
        long first = document(vehicle);
        long second = document(vehicle);
        upload(first, "a.pdf", "application/pdf", PDF).andExpect(status().isOk());
        upload(second, "b.png", "image/png", PNG).andExpect(status().isOk());
        assertThat(contents.count()).isEqualTo(2);

        deleteJson("/api/v1/documents/" + first).andExpect(status().isNoContent());
        assertThat(contents.count()).isEqualTo(1);

        deleteJson("/api/v1/vehicles/" + vehicle).andExpect(status().isNoContent());
        assertThat(contents.count()).isZero();
        assertThat(documents.count()).isZero();
    }
}
