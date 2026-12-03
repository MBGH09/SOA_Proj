import '../../core/errors/api_error.dart';
import '../models/certificate.dart';
import '../repositories/certificate_repository.dart';
import '../services/certificate_pdf_service.dart';
import 'certificate_file_sink.dart';
import 'donneurs_api.dart';

/// Contract-backed donor certificates.
///
/// The contract lists the donor's visits (`GET /dons`, scoped to the caller)
/// and returns one certificate per finished visit (`GET /dons/{id}/certificat`),
/// so the list is assembled from those two real operations.
class LiveCertificateRepository implements CertificateRepository {
  LiveCertificateRepository(this._api);

  final DonneursApi _api;

  @override
  Future<List<Certificate>> mine({String? variant}) async {
    final visits = await _api.dons();
    final certificates = <Certificate>[];
    for (final don in visits) {
      if ('${don['etape']}' != 'TERMINE') continue;
      final id = '${don['id']}';
      if (id.isEmpty || id == 'null') continue;
      try {
        certificates.add(Certificate.fromJson(await _api.certificate(id)));
      } on ApiError catch (error) {
        // A visit without a certificate (none issued, or not ready) is not an
        // error for the list.
        if (error.status == 404 || error.status == 409) continue;
        rethrow;
      }
    }
    certificates.sort((a, b) {
      final left = a.donationDate ?? DateTime.fromMillisecondsSinceEpoch(0);
      final right = b.donationDate ?? DateTime.fromMillisecondsSinceEpoch(0);
      return right.compareTo(left);
    });
    return List<Certificate>.unmodifiable(certificates);
  }

  @override
  Future<CertificateVerification> verify(
    String numero, {
    String? variant,
  }) async => CertificateVerification.fromJson(
    await _api.verifyCertificate(numero.trim().toUpperCase()),
  );

  String donationId(Certificate certificate) {
    final id = certificate.donationId;
    if (id != null && id.isNotEmpty) return id;
    throw ApiError(
      status: 501,
      message: 'CONTRACT_GAP',
      fieldErrors: {
        'certificate': 'This certificate has no donation id for PDF retrieval.',
      },
    );
  }
}

/// Retrieves the actual PDF bytes through the Gateway. Rendering/printing those
/// bytes is platform-specific; this service returns an actionable filename
/// only after a successful backend response.
class LiveCertificatePdfService implements CertificatePdfService {
  LiveCertificatePdfService(this._api);

  final DonneursApi _api;

  @override
  Future<String> download(Certificate certificate) async {
    if (!certificateFileSinkAvailable) {
      throw const ApiError(
        status: 501,
        message: 'PLATFORM_DOWNLOAD_UNAVAILABLE',
        fieldErrors: {
          'download': 'Saving certificate PDFs is not wired on this platform.',
        },
      );
    }
    final id = certificate.donationId;
    if (id == null || id.isEmpty) {
      throw const ApiError(
        status: 501,
        message: 'CONTRACT_GAP',
        fieldErrors: {
          'certificate':
              'This certificate has no donation id for PDF retrieval.',
        },
      );
    }
    final bytes = await _api.certificatePdf(id);
    if (bytes.isEmpty) {
      throw const ApiError(status: 502, message: 'EMPTY_CERTIFICATE_PDF');
    }
    final filename = '${certificate.number ?? 'certificate'}.pdf';
    saveCertificatePdf(bytes, filename);
    return filename;
  }

  @override
  Future<String> print(Certificate certificate) async {
    if (!certificateFileSinkAvailable) {
      throw const ApiError(
        status: 501,
        message: 'PLATFORM_PRINT_UNAVAILABLE',
        fieldErrors: {
          'print': 'Printing certificate PDFs is not wired on this platform.',
        },
      );
    }
    final id = certificate.donationId;
    if (id == null || id.isEmpty) {
      throw const ApiError(
        status: 501,
        message: 'CONTRACT_GAP',
        fieldErrors: {'certificate': 'This certificate has no donation id.'},
      );
    }
    final bytes = await _api.certificatePdf(id);
    if (bytes.isEmpty) {
      throw const ApiError(status: 502, message: 'EMPTY_CERTIFICATE_PDF');
    }
    openCertificatePdfForPrint(bytes);
    return '${certificate.number ?? 'certificate'}.pdf';
  }
}
