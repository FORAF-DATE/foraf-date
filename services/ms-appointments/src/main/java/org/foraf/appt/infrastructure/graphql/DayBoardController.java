package org.foraf.appt.infrastructure.graphql;

import graphql.GraphQLError;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.foraf.appt.application.port.NotFoundException;
import org.foraf.appt.application.query.DayBoardQueryHandler;
import org.foraf.appt.domain.ClinicCancellation;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentStatus;
import org.foraf.appt.domain.PaymentStatus;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.GraphQlExceptionHandler;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.graphql.execution.ErrorType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Controller;

@Controller
@PreAuthorize("hasAnyRole('RECEPTIONIST', 'ADMIN', 'OPHTHALMOLOGIST')")
public class DayBoardController {

    private final DayBoardQueryHandler board;

    public DayBoardController(DayBoardQueryHandler board) {
        this.board = board;
    }

    @QueryMapping
    public List<AppointmentNode> dayBoard(@Argument String date, @Argument UUID specialistId,
                                          @Argument AppointmentStatus status, @AuthenticationPrincipal Jwt caller) {
        return board.dayBoard(LocalDate.parse(date), visible(specialistId, caller), status).stream()
                .map(AppointmentNode::from).toList();
    }

    @QueryMapping
    public List<AppointmentNode> waitingQueue(@Argument String date, @Argument UUID specialistId,
                                              @AuthenticationPrincipal Jwt caller) {
        return board.waitingQueue(LocalDate.parse(date), visible(specialistId, caller)).stream()
                .map(AppointmentNode::from).toList();
    }

    /** An ophthalmologist sees their own appointments, whatever specialist is asked for. */
    private UUID visible(UUID requested, Jwt caller) {
        return "OPHTHALMOLOGIST".equals(caller.getClaimAsString("role"))
                ? board.ownSpecialistId(caller.getTokenValue())
                : requested;
    }

    @GraphQlExceptionHandler
    GraphQLError badDate(DateTimeParseException exception) {
        return GraphQLError.newError().errorType(ErrorType.BAD_REQUEST).message("The date must be yyyy-MM-dd")
                .build();
    }

    @GraphQlExceptionHandler
    GraphQLError notFound(NotFoundException exception) {
        return GraphQLError.newError().errorType(ErrorType.NOT_FOUND).message(exception.getMessage()).build();
    }

    public record AppointmentNode(UUID id, UUID patientId, String patientName, UUID specialistId,
                                  String specialistName, UUID serviceId, String serviceName, String startAt,
                                  String endAt, AppointmentStatus status, String checkedInAt,
                                  boolean needsReschedule, PaymentStatus paymentStatus,
                                  ClinicCancellation clinicCancellation) {

        static AppointmentNode from(DayBoardQueryHandler.Entry entry) {
            Appointment appointment = entry.named().appointment();
            return new AppointmentNode(appointment.id(), appointment.patientId(), entry.patientName(),
                    appointment.specialistId(), entry.named().specialistName(), appointment.serviceId(),
                    entry.named().serviceName(), appointment.slot().start().toString(),
                    appointment.slot().end().toString(), appointment.status(),
                    appointment.checkedInAt() == null ? null : appointment.checkedInAt().toString(),
                    appointment.needsReschedule(), entry.named().paymentStatus(),
                    entry.named().clinicCancellation());
        }
    }
}
