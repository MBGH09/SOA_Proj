import '../../core/network/api_client.dart';

/// Typed calls to `service-donneurs`, always through the Gateway (S1-02).
///
/// One class per resource keeps the paths in one reviewable place; the live
/// repositories map the contract JSON to the app models.
class DonneursApi {
  DonneursApi(this._client);

  final ApiClient _client;

  // --- donors ---------------------------------------------------------------

  Future<Map<String, dynamic>> register(Map<String, dynamic> body) async =>
      _map(await _client.post('/api/v1/donneurs', body: body));

  /// The donor directory. A donor sees only their own record; staff and
  /// admins may filter by group, city and exact CIN.
  Future<List<Map<String, dynamic>>> donors({
    String? groupe,
    String? ville,
    String? cin,
    int? page,
    int? size,
  }) async {
    final query = <String, dynamic>{};
    if (groupe != null) query['groupe'] = groupe;
    if (ville != null) query['ville'] = ville;
    if (cin != null) query['cin'] = cin;
    if (page != null) query['page'] = page;
    if (size != null) query['size'] = size;
    return _list(await _client.get('/api/v1/donneurs', query: query));
  }

  Future<Map<String, dynamic>> donor(String donorId) async =>
      _map(await _client.get('/api/v1/donneurs/$donorId'));

  Future<Map<String, dynamic>> eligibility(String donorId) async =>
      _map(await _client.get('/api/v1/donneurs/$donorId/eligibilite'));

  // --- centres and slots ----------------------------------------------------

  Future<List<Map<String, dynamic>>> centres() async =>
      _list(await _client.get('/api/v1/centres'));

  Future<List<Map<String, dynamic>>> creneaux(
    String centreId,
    DateTime date,
  ) async => _list(
    await _client.get(
      '/api/v1/centres/$centreId/creneaux',
      query: {'date': _date(date)},
    ),
  );

  /// Opens the slots of one staff session (C5).
  ///
  /// The contract defines `POST /centres/{id}/creneaux` for **one**
  /// `CreneauRequest` and answers the created slot; the UI builds a range, so
  /// the calls are sent one by one and the answers are collected.
  Future<List<Map<String, dynamic>>> createCreneaux(
    String centreId,
    List<Map<String, dynamic>> body,
  ) async {
    final created = <Map<String, dynamic>>[];
    for (final slot in body) {
      created.add(
        _map(
          await _client.post(
            '/api/v1/centres/$centreId/creneaux',
            body: slot,
          ),
        ),
      );
    }
    return created;
  }

  // --- appointments ---------------------------------------------------------

  Future<List<Map<String, dynamic>>> appointments({
    String? statut,
    String? date,
    String? centreId,
  }) async {
    final query = <String, dynamic>{};
    if (statut != null) query['statut'] = statut;
    if (date != null) query['date'] = date;
    if (centreId != null) query['centreId'] = centreId;
    return _list(await _client.get('/api/v1/rendez-vous', query: query));
  }

  Future<Map<String, dynamic>> appointment(String id) async =>
      _map(await _client.get('/api/v1/rendez-vous/$id'));

  Future<Map<String, dynamic>> createAppointment(
    Map<String, dynamic> body,
  ) async => _map(await _client.post('/api/v1/rendez-vous', body: body));

  Future<Map<String, dynamic>> patchAppointment(
    String id,
    Map<String, dynamic> body,
  ) async => _map(await _client.patch('/api/v1/rendez-vous/$id', body: body));

  /// Cancels a planned appointment (`PUT /rendez-vous/{id}/annuler`).
  Future<Map<String, dynamic>> cancelAppointment(String id) async =>
      _map(await _client.put('/api/v1/rendez-vous/$id/annuler'));

  /// Mark a planned appointment the donor did not attend as `ABSENT` (C1).
  Future<Map<String, dynamic>> markAbsence(String id) async =>
      _map(await _client.post('/api/v1/rendez-vous/$id/absence'));

  // --- certificates ---------------------------------------------------------

  Future<Map<String, dynamic>> verifyCertificate(String numero) async =>
      _map(await _client.get('/api/v1/certificats/$numero'));

  /// The JSON form of one donation certificate (issued or preparing).
  Future<Map<String, dynamic>> certificate(String donationId) async =>
      _map(await _client.get('/api/v1/dons/$donationId/certificat'));

  /// The PDF form of a certificate (`Accept: application/pdf`).
  Future<List<int>> certificatePdf(String donationId) =>
      _client.getBytes('/api/v1/dons/$donationId/certificat');

  // --- donation visits ------------------------------------------------------

  Future<Map<String, dynamic>> createDon(Map<String, dynamic> body) async =>
      _map(await _client.post('/api/v1/dons', body: body));

  /// The visits visible to the session (a donor only sees their own).
  Future<List<Map<String, dynamic>>> dons({
    String? donneurId,
    String? centreId,
    String? date,
    String? etape,
  }) async {
    final query = <String, dynamic>{};
    if (donneurId != null) query['donneurId'] = donneurId;
    if (centreId != null) query['centreId'] = centreId;
    if (date != null) query['date'] = date;
    if (etape != null) query['etape'] = etape;
    return _list(await _client.get('/api/v1/dons', query: query));
  }

  Future<Map<String, dynamic>> don(String id) async =>
      _map(await _client.get('/api/v1/dons/$id'));

  /// Completes the reception of a visit already sitting at `ACCUEIL`.
  Future<Map<String, dynamic>> recordReception(
    String id,
    Map<String, dynamic> body,
  ) async => _map(await _client.post('/api/v1/dons/$id/reception', body: body));

  Future<Map<String, dynamic>> recordInterview(
    String id,
    Map<String, dynamic> body,
  ) async => _map(await _client.post('/api/v1/dons/$id/entretien', body: body));

  Future<Map<String, dynamic>> recordCollection(
    String id,
    Map<String, dynamic> body,
  ) async =>
      _map(await _client.post('/api/v1/dons/$id/prelevement', body: body));

  Future<Map<String, dynamic>> recordRest(
    String id,
    Map<String, dynamic> body,
  ) async => _map(await _client.post('/api/v1/dons/$id/repos', body: body));

  // --- deferrals ------------------------------------------------------------

  Future<List<Map<String, dynamic>>> deferrals(String donorId) async =>
      _list(await _client.get('/api/v1/donneurs/$donorId/ajournements'));

  Future<Map<String, dynamic>> addDeferral(
    String donorId,
    Map<String, dynamic> body,
  ) async => _map(
    await _client.post('/api/v1/donneurs/$donorId/ajournements', body: body),
  );

  // --- helpers --------------------------------------------------------------

  static String _date(DateTime date) =>
      '${date.year.toString().padLeft(4, '0')}-'
      '${date.month.toString().padLeft(2, '0')}-'
      '${date.day.toString().padLeft(2, '0')}';

  static Map<String, dynamic> _map(Object? value) =>
      Map<String, dynamic>.from(value as Map);

  static List<Map<String, dynamic>> _list(Object? value) => (value as List)
      .map((item) => Map<String, dynamic>.from(item as Map))
      .toList(growable: false);
}
