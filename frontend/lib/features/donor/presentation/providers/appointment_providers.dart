import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/config/app_config.dart';
import '../../../../core/network/network_providers.dart';
import '../../../../core/providers/core_providers.dart';
import '../../../../core/session/donor_session.dart';
import '../../../../data/mock/mock_appointment_repository.dart';
import '../../../../data/models/appointment.dart';
import '../../../../data/models/appointment_summary.dart';
import '../../../../data/models/centre.dart';
import '../../../../data/models/slot.dart';
import '../../../../data/remote/donneurs_api.dart';
import '../../../../data/remote/live_appointment_repository.dart';
import '../../../../data/repositories/appointment_repository.dart';

/// Centres, slots and appointments: local fixtures by default, the Gateway
/// only for the features listed in [AppConfig.liveFeatures] (S1-02/S1-10).
final appointmentRepositoryProvider = Provider<AppointmentRepository>((ref) {
  if (!AppConfig.isLive('appointments')) {
    return MockAppointmentRepository(clock: ref.watch(clockProvider));
  }
  return LiveAppointmentRepository(
    DonneursApi(ref.watch(apiClientProvider)),
    ref.watch(donorSessionProvider),
    clock: ref.watch(clockProvider),
  );
});

final upcomingAppointmentsProvider = FutureProvider<List<Appointment>>(
  (ref) => ref.watch(appointmentRepositoryProvider).upcoming(),
  retry: noRetry,
);

final pastAppointmentsProvider = FutureProvider<List<Appointment>>(
  (ref) => ref.watch(appointmentRepositoryProvider).past(),
  retry: noRetry,
);

final appointmentSummaryProvider = FutureProvider<AppointmentSummary>(
  (ref) => ref.watch(appointmentRepositoryProvider).summary(),
  retry: noRetry,
);

final centresProvider = FutureProvider<List<Centre>>(
  (ref) => ref.watch(appointmentRepositoryProvider).centres(),
  retry: noRetry,
);

/// Free slots of a centre for the booking flow.
final slotDaysProvider = FutureProvider.family<List<SlotDay>, String>(
  (ref, centreId) =>
      ref.watch(appointmentRepositoryProvider).days(centreId: centreId),
  retry: noRetry,
);

/// Free slots offered when moving an existing appointment.
final moveDaysProvider = FutureProvider.family<List<SlotDay>, String>(
  (ref, centreId) => ref
      .watch(appointmentRepositoryProvider)
      .days(centreId: centreId, forMove: true),
  retry: noRetry,
);