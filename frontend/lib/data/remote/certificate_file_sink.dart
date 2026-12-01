import 'certificate_file_sink_stub.dart'
    if (dart.library.html) 'certificate_file_sink_web.dart'
    as platform;

void saveCertificatePdf(List<int> bytes, String filename) =>
    platform.saveCertificatePdf(bytes, filename);

void openCertificatePdfForPrint(List<int> bytes) =>
    platform.openCertificatePdfForPrint(bytes);

bool get certificateFileSinkAvailable => platform.certificateFileSinkAvailable;
