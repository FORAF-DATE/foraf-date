package org.foraf.medp.functional;

import io.grpc.Metadata;
import io.grpc.Server;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.ServerInterceptors;
import io.grpc.Status;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.foraf.medp.infrastructure.client.proto.CatalogValidationServiceGrpc;
import org.foraf.medp.infrastructure.client.proto.ServiceSummary;
import org.foraf.medp.infrastructure.client.proto.SpecialtyServicesRequest;
import org.foraf.medp.infrastructure.client.proto.SpecialtyServicesResponse;

/** A real gRPC server standing in for MS-Service-Catalog; it records the token and specialties of each call. */
class CatalogGrpcStub {

    final List<String> authorizations = new CopyOnWriteArrayList<>();
    final List<List<String>> requests = new CopyOnWriteArrayList<>();
    final List<ServiceSummary> services = new ArrayList<>();
    volatile boolean unavailable;
    private final Server server;

    CatalogGrpcStub() {
        ServerInterceptor recordToken = new ServerInterceptor() {
            @Override
            public <Q, R> ServerCall.Listener<Q> interceptCall(ServerCall<Q, R> call, Metadata headers,
                                                               ServerCallHandler<Q, R> next) {
                authorizations.add(headers.get(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER)));
                return next.startCall(call, headers);
            }
        };
        var service = new CatalogValidationServiceGrpc.CatalogValidationServiceImplBase() {
            @Override
            public void listServicesBySpecialties(SpecialtyServicesRequest request,
                                                  StreamObserver<SpecialtyServicesResponse> observer) {
                requests.add(List.copyOf(request.getSpecialtyIdsList()));
                if (unavailable) {
                    observer.onError(Status.UNAVAILABLE.asException());
                    return;
                }
                observer.onNext(SpecialtyServicesResponse.newBuilder().addAllServices(services).build());
                observer.onCompleted();
            }
        };
        try {
            server = NettyServerBuilder.forPort(0)
                    .addService(ServerInterceptors.intercept(service, recordToken)).build().start();
        } catch (IOException ex) {
            throw new IllegalStateException("The catalog gRPC stub did not start", ex);
        }
    }

    String address() {
        return "localhost:" + server.getPort();
    }

    void reset() {
        authorizations.clear();
        requests.clear();
        services.clear();
        unavailable = false;
    }
}
