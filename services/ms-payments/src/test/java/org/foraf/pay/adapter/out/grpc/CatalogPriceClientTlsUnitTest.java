package org.foraf.pay.adapter.out.grpc;

import static org.assertj.core.api.Assertions.assertThat;

import io.grpc.Grpc;
import io.grpc.InsecureServerCredentials;
import io.grpc.Server;
import io.grpc.ServerCredentials;
import io.grpc.TlsServerCredentials;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.Base64;
import javax.net.ssl.KeyManagerFactory;
import org.foraf.pay.adapter.out.grpc.proto.CatalogValidationServiceGrpc;
import org.foraf.pay.adapter.out.grpc.proto.StandardPriceRequest;
import org.foraf.pay.adapter.out.grpc.proto.StandardPriceResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CatalogPriceClientTlsUnitTest {

    private static final char[] PASSWORD = "only-for-this-test".toCharArray();
    private static final String NAME = "catalog.test.internal";

    @TempDir
    Path directory;

    @Test
    void readsThePriceOverTlsTrustingTheGivenCertificate() throws Exception {
        KeyStore store = selfSigned();
        KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store, PASSWORD);
        Server catalog = catalog(TlsServerCredentials.newBuilder().keyManager(keys.getKeyManagers()).build());
        String certificate = "-----BEGIN CERTIFICATE-----\n"
                + Base64.getMimeEncoder().encodeToString(store.getCertificate("catalog").getEncoded())
                + "\n-----END CERTIFICATE-----\n";
        CatalogPriceClient client = new CatalogPriceClient("localhost:" + catalog.getPort(),
                Base64.getEncoder().encodeToString(certificate.getBytes()), NAME);
        try {
            assertThat(client.current("token").amountCents()).isEqualTo(1500);
        } finally {
            client.close();
            catalog.shutdownNow();
        }
    }

    @Test
    void staysInPlainTextWithoutACertificate() throws IOException {
        Server catalog = catalog(InsecureServerCredentials.create());
        CatalogPriceClient client = new CatalogPriceClient("localhost:" + catalog.getPort(), "", "");
        try {
            assertThat(client.current("token").currency()).isEqualTo("USD");
        } finally {
            client.close();
            catalog.shutdownNow();
        }
    }

    private static Server catalog(ServerCredentials credentials) throws IOException {
        return Grpc.newServerBuilderForPort(0, credentials)
                .addService(new CatalogValidationServiceGrpc.CatalogValidationServiceImplBase() {
                    @Override
                    public void getStandardPrice(StandardPriceRequest request,
                                                 StreamObserver<StandardPriceResponse> response) {
                        response.onNext(StandardPriceResponse.newBuilder()
                                .setAmountCents(1500).setCurrency("USD").build());
                        response.onCompleted();
                    }
                })
                .build()
                .start();
    }

    /** A certificate made for this run, so that no private key lives in the repository. */
    private KeyStore selfSigned() throws Exception {
        Path file = directory.resolve("catalog.p12");
        Process keytool = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                "-genkeypair", "-alias", "catalog", "-keyalg", "RSA", "-keysize", "2048", "-validity", "1",
                "-dname", "CN=" + NAME, "-ext", "SAN=dns:" + NAME, "-storetype", "PKCS12",
                "-keystore", file.toString(), "-storepass", new String(PASSWORD)).inheritIO().start();
        assertThat(keytool.waitFor()).isZero();
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (InputStream content = Files.newInputStream(file)) {
            store.load(content, PASSWORD);
        }
        return store;
    }
}
