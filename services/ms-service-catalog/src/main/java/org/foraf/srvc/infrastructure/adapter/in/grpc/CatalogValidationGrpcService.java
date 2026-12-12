package org.foraf.srvc.infrastructure.adapter.in.grpc;

import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.CatalogValidationServiceGrpc;
import org.springframework.stereotype.Service;

/**
 * Registers the {@code CatalogValidationService} gRPC endpoint. The {@code ValidateServiceAndSpecialist} call
 * is implemented with the compatibility policy in {@code SRVC-DEV-03-01}; until then the server answers
 * {@code UNIMPLEMENTED}.
 */
@Service
public class CatalogValidationGrpcService extends CatalogValidationServiceGrpc.CatalogValidationServiceImplBase {
}
