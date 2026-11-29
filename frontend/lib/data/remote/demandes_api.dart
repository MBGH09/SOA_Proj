import '../../core/network/api_client.dart';

/// Typed calls to `service-demandes`, always through the Gateway (S1-02).
///
/// The contract paths live in one place, so the live repositories only map
/// JSON to the app models.
class DemandesApi {
  DemandesApi(this._client);

  final ApiClient _client;

  // --- requests -------------------------------------------------------------

  Future<Map<String, dynamic>> createRequest(Map<String, dynamic> body) async =>
      _map(await _client.post('/api/v1/demandes', body: body));

  Future<List<Map<String, dynamic>>> requests({
    String? statut,
    String? hopitalId,
  }) async {
    final query = <String, dynamic>{};
    if (statut != null) query['statut'] = statut;
    if (hopitalId != null) query['hopitalId'] = hopitalId;
    return _list(await _client.get('/api/v1/demandes', query: query));
  }

  Future<Map<String, dynamic>> request(String id) async =>
      _map(await _client.get('/api/v1/demandes/$id'));

  Future<Map<String, dynamic>> patchRequest(
    String id,
    Map<String, dynamic> body,
  ) async => _map(await _client.patch('/api/v1/demandes/$id', body: body));

  // --- compensation ---------------------------------------------------------

  Future<Map<String, dynamic>> addCompensation(
    String requestId,
    String numeroCertificat,
  ) async => _map(
    await _client.post(
      '/api/v1/demandes/$requestId/compensations',
      body: {'numeroCertificat': numeroCertificat},
    ),
  );

  // --- stock ----------------------------------------------------------------

  Future<List<Map<String, dynamic>>> stockLevels({
    String? lieuId,
    String? groupeSanguin,
  }) async {
    final query = <String, dynamic>{};
    if (lieuId != null) query['lieuId'] = lieuId;
    if (groupeSanguin != null) query['groupeSanguin'] = groupeSanguin;
    return _list(await _client.get('/api/v1/stock/niveaux', query: query));
  }

  // --- helpers --------------------------------------------------------------

  static Map<String, dynamic> _map(Object? value) =>
      Map<String, dynamic>.from(value as Map);

  static List<Map<String, dynamic>> _list(Object? value) => (value as List)
      .map((item) => Map<String, dynamic>.from(item as Map))
      .toList(growable: false);
}
