import '../models/appeal.dart';
import '../models/blood_component.dart';
import '../models/blood_group.dart';

/// Public blood appeals (`/appels`, S6-07).
///
/// Donors read the open list; the hospital opens and closes appeals. The mock
/// keeps the same surface so both modes share one screen.
abstract interface class AppealRepository {
  /// The appeals a donor can answer (`?statut=OUVERT`).
  Future<List<Appeal>> fetchOpenAppeals();

  /// Every appeal, newest first, optionally filtered by `OUVERT`/`FERME`.
  Future<List<Appeal>> fetchAppeals({String? status});

  /// Open a manual appeal (`POST /appels`, HOPITAL/ADMIN).
  Future<Appeal> open({
    required BloodGroup bloodGroup,
    required BloodComponent component,
    String? centreId,
  });

  /// Close an appeal (`PATCH /appels/{id}`, idempotent).
  Future<Appeal> close(String id);
}
