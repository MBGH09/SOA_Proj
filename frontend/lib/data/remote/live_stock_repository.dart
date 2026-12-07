import '../../core/errors/api_error.dart';
import '../../core/time/clock.dart';
import '../models/blood_component.dart';
import '../models/blood_group.dart';
import '../models/stock_level.dart';
import '../repositories/request_repository.dart';
import 'demandes_api.dart';

/// Stock levels and alert thresholds through the Gateway (Demandes service).
///
/// `NiveauStock` carries the place name, the available quantity, the reserved
/// and in-qualification counts, and the alert threshold. The threshold write
/// is `PUT /stock/lieux/{lieuId}/seuils`, which answers the recalculated levels.
class LiveStockRepository implements StockRepository {
  LiveStockRepository(this._api, {this.clock = const SystemClock()});

  final DemandesApi _api;
  final Clock clock;

  /// Emits each decoded SSE update for one place.
  Stream<void> watch(String siteId) => _api.stockEvents(siteId).map((_) {});

  @override
  Future<List<StockSite>> sites() async {
    final raw = await _api.stockLevels();
    final byId = <String, String>{};
    for (final item in raw) {
      final id = '${item['lieuId']}';
      byId[id] = '${item['lieuNom'] ?? id}';
    }
    final sites =
        byId.entries
            .map((entry) => StockSite(id: entry.key, name: entry.value))
            .toList(growable: false)
          ..sort((a, b) => a.name.compareTo(b.name));
    return List<StockSite>.unmodifiable(sites);
  }

  @override
  Future<StockSnapshot> snapshot(String siteId, {String? variant}) async {
    final raw = await _api.stockLevels(lieuId: siteId);
    if (raw.isEmpty) {
      throw ApiError(
        status: 404,
        message: 'STOCK_SITE_NOT_FOUND',
        fieldErrors: {'site': 'No stock level is published for $siteId.'},
      );
    }

    final levels = raw.map(_levelFromContract).toList(growable: false)
      ..sort(_byBoardOrder);
    final quantities = levels.fold<int>(
      0,
      (sum, level) => sum + level.quantity,
    );
    final reserved = raw.fold<int>(
      0,
      (sum, item) => sum + (item['reserve'] as int? ?? 0),
    );
    final inQualification = raw.fold<int>(
      0,
      (sum, item) => sum + (item['enQualification'] as int? ?? 0),
    );
    final below = levels.where((level) => level.isLow).length;
    final name = '${raw.first['lieuNom'] ?? siteId}';

    return StockSnapshot(
      site: StockSite(id: siteId, name: name),
      levels: List<StockLevel>.unmodifiable(levels),
      stats: StockStats(
        available: quantities,
        reserved: reserved,
        inQualification: inQualification,
        belowThreshold: below,
      ),
      updatedAt: _latest(raw),
    );
  }

  @override
  Future<ThresholdSnapshot> thresholds(String siteId, {String? variant}) async {
    final snapshot = await this.snapshot(siteId);
    return ThresholdSnapshot(
      site: snapshot.site,
      rules: [
        for (final level in snapshot.levels)
          ThresholdRule(
            bloodGroup: level.bloodGroup,
            component: level.component,
            threshold: level.threshold,
            current: level.quantity,
          ),
      ],
      audit: const [],
    );
  }

  @override
  Future<ThresholdSnapshot> saveThresholds(
    String siteId,
    List<ThresholdRule> rules, {
    String? variant,
  }) async {
    if (rules.isEmpty) {
      throw const ApiError(
        status: 400,
        message: 'NO_THRESHOLDS',
        fieldErrors: {'thresholds': 'At least one threshold is required.'},
      );
    }
    await _api.updateThresholds(siteId, [
      for (final rule in rules)
        {
          'groupeSanguin': rule.bloodGroup.apiValue,
          'composant': rule.component.apiValue,
          'seuilAlerte': rule.threshold,
        },
    ]);
    return thresholds(siteId);
  }

  // --- contract mapping -----------------------------------------------------

  StockLevel _levelFromContract(Map<String, dynamic> json) {
    final group =
        BloodGroup.fromApi('${json['groupeSanguin']}') ?? BloodGroup.oNeg;
    final component = BloodComponent.fromApi('${json['composant']}');
    final quantity = json['quantite'] as int? ?? 0;
    final threshold = json['seuilAlerte'] as int? ?? 0;
    return StockLevel(
      bloodGroup: group,
      component: component,
      quantity: quantity,
      threshold: threshold,
      // The service already grades the level; recompute only when absent.
      alert: json['niveau'] == null
          ? StockAlert.forLevel(quantity, threshold)
          : StockAlert.fromApi('${json['niveau']}'),
    );
  }

  static int _byBoardOrder(StockLevel a, StockLevel b) {
    final byGroup = a.bloodGroup.index.compareTo(b.bloodGroup.index);
    if (byGroup != 0) return byGroup;
    return a.component.index.compareTo(b.component.index);
  }

  DateTime _latest(List<Map<String, dynamic>> raw) {
    DateTime? latest;
    for (final item in raw) {
      final value = item['timestamp'];
      if (value == null) continue;
      final parsed = DateTime.tryParse('$value');
      if (parsed == null) continue;
      if (latest == null || parsed.isAfter(latest)) latest = parsed;
    }
    return latest?.toLocal() ?? clock.now();
  }
}
