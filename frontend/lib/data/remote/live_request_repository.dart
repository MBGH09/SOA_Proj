import '../../core/config/app_config.dart';
import '../../core/time/clock.dart';
import '../models/blood_component.dart';
import '../models/blood_group.dart';
import '../models/blood_request.dart';
import '../repositories/request_repository.dart';
import 'demandes_api.dart';

/// Hospital requests through the Gateway (S1-02/S1-10).
///
/// The `Demande` payload has no note, no delivery window and no certificate
/// list; those are display-only fields of the mock. The mapping below derives
/// what it can from the status and the urgency, and leaves the rest null so a
/// screen shows "—" rather than a made-up value.
class LiveRequestRepository implements RequestRepository {
  LiveRequestRepository(
    this._api, {
    this.clock = const SystemClock(),
    this.hospitalId = AppConfig.hospitalId,
    this.hospitalName = AppConfig.hospitalName,
  });

  final DemandesApi _api;
  final Clock clock;
  final String hospitalId;
  final String hospitalName;

  @override
  Future<BloodRequest> create(
    BloodRequestDraft draft, {
    String? variant,
  }) async {
    draft.validate();
    final json = await _api.createRequest(
      draft.toJson(hospitalId: hospitalId, hospitalName: hospitalName),
    );
    return _fromContract(json);
  }

  @override
  Future<List<BloodRequest>> requests({String? variant}) async {
    final raw = await _api.requests(hopitalId: hospitalId);
    final requests = raw.map(_fromContract).toList(growable: false)
      ..sort((a, b) => b.createdAt.compareTo(a.createdAt));
    return List<BloodRequest>.unmodifiable(requests);
  }

  @override
  Future<BloodRequest> byId(String id, {String? variant}) async =>
      _fromContract(await _api.request(id));

  /// The four figures, counted from the hospital's requests.
  ///
  /// The contract has no summary endpoint, so H2 counts the list it already
  /// reads: open requests, those on the way, those delivered this week and the
  /// units still needed today.
  @override
  Future<RequestSummary> summary({String? variant}) async {
    final requests = await this.requests();
    final now = clock.now();
    final today = DateTime(now.year, now.month, now.day);
    final weekAgo = today.subtract(const Duration(days: 7));

    var open = 0;
    var inDelivery = 0;
    var deliveredThisWeek = 0;
    var unitsNeededToday = 0;

    for (final request in requests) {
      if (request.status.isOpen) {
        open++;
        if (!request.createdAt.isBefore(today)) {
          unitsNeededToday += request.units;
        }
      }
      if (request.status == RequestStatus.supplying) inDelivery++;
      if (request.status == RequestStatus.satisfied &&
          !request.createdAt.isBefore(weekAgo)) {
        deliveredThisWeek++;
      }
    }

    return RequestSummary(
      openRequests: open,
      inDelivery: inDelivery,
      deliveredThisWeek: deliveredThisWeek,
      unitsNeededToday: unitsNeededToday,
    );
  }

  @override
  Future<BloodRequest> addCompensation(
    String requestId,
    String certificateNumber, {
    String? variant,
  }) async {
    await _api.addCompensation(requestId, certificateNumber.trim());
    // The POST answers the compensation; the screen needs the request with its
    // new counter and status.
    return _fromContract(await _api.request(requestId));
  }

  @override
  Future<BloodRequest> correctCompensation(
    String requestId,
    int received, {
    String? variant,
  }) async {
    final json = await _api.patchRequest(requestId, {
      'compensationRecue': received,
    });
    return _fromContract(json);
  }

  // --- contract mapping -----------------------------------------------------

  BloodRequest _fromContract(Map<String, dynamic> json) {
    final status = RequestStatus.fromApi(json['statut'] as String?);
    final urgency = RequestUrgency.fromApi(json['urgence'] as String?);
    final createdAt = DateTime.parse(json['dateCreation'] as String).toLocal();
    final reference = json['referenceApprovisionnement'] as String?;
    final source = switch (status) {
      RequestStatus.satisfied => SupplySource.localBank,
      RequestStatus.supplying => SupplySource.regionalCentre,
      RequestStatus.shortage => SupplySource.nationalService,
      _ => null,
    };
    final reserved =
        status == RequestStatus.satisfied || status == RequestStatus.supplying;

    return BloodRequest(
      id: '${json['id']}',
      hospitalId: '${json['hopitalId']}',
      hospitalName: '${json['hopitalNom']}',
      patientRef: '${json['patientRef']}',
      reason: RequestReason.fromApi(json['motif'] as String?),
      bloodGroup:
          BloodGroup.fromApi('${json['groupeSanguin']}') ?? BloodGroup.oNeg,
      component: BloodComponent.fromApi('${json['composant']}'),
      units: json['quantitePoches'] as int? ?? 0,
      urgency: urgency,
      status: status,
      // `Demande` has one timestamp: the last change is not exposed, so both
      // lines date from the creation.
      createdAt: createdAt,
      updatedAt: createdAt,
      compensationRequested: json['compensationDemande'] as int?,
      compensationReceived: json['compensationRecue'] as int? ?? 0,
      reservationReference: reference,
      reservationStatus: switch (status) {
        RequestStatus.satisfied => 'Reserved',
        RequestStatus.supplying => 'Order placed',
        RequestStatus.shortage => 'No supply',
        _ => null,
      },
      suppliedBy: switch (source) {
        SupplySource.localBank => 'Local bank · this hospital',
        SupplySource.regionalCentre => 'Regional centre · CRTS Sfax',
        SupplySource.nationalService => 'National service · CNTS',
        null => null,
      },
      supplySource: source,
      trackingReference: reference,
      deliveryFrom: switch (source) {
        SupplySource.localBank => 'This hospital · blood bank',
        SupplySource.regionalCentre => 'CRTS Sfax',
        SupplySource.nationalService => 'CNTS national',
        null => null,
      },
      deliveryTo: reserved ? 'This hospital · blood bank' : null,
      estimatedMinutes: reserved ? urgency.deliveryMinutes(source) : null,
      deliveryStage: reserved ? DeliveryStage.reserved : null,
    );
  }
}
