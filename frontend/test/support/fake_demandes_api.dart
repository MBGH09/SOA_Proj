import 'package:blood_network/data/remote/demandes_api.dart';

class FakeDemandesApi implements DemandesApi {
  List<Map<String, dynamic>> requestRows = [];
  List<Map<String, dynamic>> stockRows = [];
  Map<String, dynamic>? createdBody;
  Map<String, dynamic>? onPatch;
  Map<String, dynamic>? onCompensation;

  @override
  Future<Map<String, dynamic>> createRequest(Map<String, dynamic> body) async {
    createdBody = body;
    return requestRows.first;
  }

  @override
  Future<List<Map<String, dynamic>>> requests({
    String? statut,
    String? hopitalId,
  }) async => requestRows;

  @override
  Future<Map<String, dynamic>> request(String id) async =>
      requestRows.firstWhere((row) => '${row['id']}' == id);

  @override
  Future<Map<String, dynamic>> patchRequest(
    String id,
    Map<String, dynamic> body,
  ) async => onPatch ?? requestRows.first;

  @override
  Future<Map<String, dynamic>> addCompensation(
    String requestId,
    String numeroCertificat,
  ) async => onCompensation ?? {'id': requestId};

  @override
  Future<List<Map<String, dynamic>>> stockLevels({
    String? lieuId,
    String? groupeSanguin,
  }) async => stockRows
      .where((row) => lieuId == null || row['lieuId'] == lieuId)
      .toList();
}
