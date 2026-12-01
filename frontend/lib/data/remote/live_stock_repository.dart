import '../../core/errors/api_error.dart';
import '../../core/time/clock.dart';
import '../models/blood_component.dart';
import '../models/blood_group.dart';
import '../models/stock_level.dart';
import '../repositories/request_repository.dart';
import 'demandes_api.dart';

/// Stock levels through the Gateway (`/stock/niveaux`, Demandes service).
///
/// The contract exposes the levels only: a site has a `lieuId` but no display
/// name, the four figures do not include reserved or in-qualification units,
/// and there is no threshold write endpoint. The reads map what exists; a
/// write answers 501 instead of pretending.
class LiveStockRepository implements StockRepository {
  LiveStockRepository(this._api, {this.clock = const SystemClock()});

  final DemandesApi _api;
  final Clock clock;

  @override
  Future<List<StockSite>> sites() async {
    final raw = await _api.stockLevels();
    final ids = <String>{for (final item in raw) '${item['lieuId']}'};
    final sites =
        ids.map((id) => StockSite(id: id, name: id)).toList(growable: false)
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
    final below = levels.where((level) => level.isLow).length;

    return StockSnapshot(
      site: StockSite(id: siteId, name: siteId),
      levels: List<StockLevel>.unmodifiable(levels),
      stats: StockStats(
        available: quantities,
        // `NiveauStock` carries no reservation or qualification figure.
        reserved: 0,
        inQualification: 0,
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
  }) async => throw contractGap(
    'The stock contract has no endpoint to save alert thresholds yet.',
    field: 'thresholds',
  );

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
