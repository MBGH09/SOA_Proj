import '../../core/format/formatters.dart';
import '../models/appeal.dart';
import '../models/blood_component.dart';
import '../models/blood_group.dart';
import '../repositories/appeal_repository.dart';
import 'demandes_api.dart';

/// Public appeals through the Gateway (`/api/v1/appels`, S6-07).
///
/// The contract answers `groupeSanguin`, `composant`, `centreCibleId`,
/// `statut`, `dateOuverture` and `dateFermeture`; it has no donor target or
/// booked count, so those two stay null and the card shows the opening date
/// only. The level is `OUVERT` for every live appeal: the service does not
/// grade urgency, it opens appeals on shortage or by hand.
class LiveAppealRepository implements AppealRepository {
  LiveAppealRepository(this._api);

  final DemandesApi _api;

  @override
  Future<List<Appeal>> fetchOpenAppeals() => fetchAppeals(status: 'OUVERT');

  @override
  Future<List<Appeal>> fetchAppeals({String? status}) async {
    final raw = await _api.appeals(statut: status);
    return raw.map(_fromContract).toList(growable: false);
  }

  @override
  Future<Appeal> open({
    required BloodGroup bloodGroup,
    required BloodComponent component,
    String? centreId,
  }) async {
    final centre = centreId?.trim();
    final json = await _api.openAppeal({
      'groupeSanguin': bloodGroup.apiValue,
      'composant': component.apiValue,
      if (centre != null && centre.isNotEmpty) 'centreCibleId': centre,
    });
    return _fromContract(json);
  }

  @override
  Future<Appeal> close(String id) async =>
      _fromContract(await _api.closeAppeal(id));

  Appeal _fromContract(Map<String, dynamic> json) {
    final group =
        BloodGroup.fromApi('${json['groupeSanguin']}') ?? BloodGroup.oNeg;
    final component = BloodComponent.fromApi('${json['composant']}');
    final opened = DateTime.tryParse('${json['dateOuverture']}')?.toLocal();
    final centre = (json['centreCibleId'] as String?)?.trim();

    return Appeal(
      id: '${json['id']}',
      bloodGroup: group.code,
      bloodGroupLabel: group.label,
      component: component.label,
      place: centre == null || centre.isEmpty ? 'National network' : centre,
      openedLabel: opened == null
          ? 'Opened recently'
          : 'Opened ${AppFormatters.dayMonthTime(opened)}',
      status: '${json['statut'] ?? 'OUVERT'}',
    );
  }
}
