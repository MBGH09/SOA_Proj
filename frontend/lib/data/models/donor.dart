import 'blood_group.dart';

/// The registration form as the donor filled it, before the backend assigns an id.
class DonorDraft {
  const DonorDraft({
    required this.fullName,
    required this.cin,
    required this.dateOfBirth,
    required this.weightKg,
    required this.bloodGroup,
    required this.city,
    required this.phone,
    required this.premierDon,
    required this.password,
  });

  final String fullName;

  /// National ID card number. Unique — the contract returns 409 on a duplicate.
  final String cin;
  final DateTime dateOfBirth;
  final int weightKg;
  final BloodGroup bloodGroup;
  final String city;
  final String phone;

  /// True when the donor has never given blood (rule R2, `premierDon`).
  final bool premierDon;

  /// Chosen at registration; the service stores only a hash. It is what the
  /// donor types with their CIN to sign in later, so the app never keeps it.
  final String password;

  Map<String, dynamic> toJson() => {
    // The contract splits the full name into nom / prenom; the form keeps one
    // field, so the first word is the first name and the rest the last name.
    'nom': _lastName(fullName),
    'prenom': _firstName(fullName),
    'cin': cin,
    'dateNaissance': dateOfBirth.toIso8601String().split('T').first,
    'poidsKg': weightKg,
    'groupeSanguin': bloodGroup.apiValue,
    'ville': city,
    'telephone': phone,
    'premierDon': premierDon,
    'motDePasse': password,
  };

  static String _firstName(String value) => value.trim().split(' ').first;

  static String _lastName(String value) {
    final parts = value.trim().split(RegExp(r'\s+'));
    return parts.length <= 1 ? parts.first : parts.sublist(1).join(' ');
  }
}

/// A registered donor, as the API returns it.
class Donor {
  const Donor({
    required this.id,
    required this.fullName,
    required this.cin,
    required this.dateOfBirth,
    required this.weightKg,
    required this.bloodGroup,
    required this.city,
    required this.phone,
    this.premierDon = false,
  });

  final String id;
  final String fullName;
  final String cin;
  final DateTime dateOfBirth;
  final int weightKg;
  final BloodGroup bloodGroup;
  final String city;
  final String phone;

  /// True until the first donation is finished (rule R2).
  final bool premierDon;

  /// Whole years, as eligibility rules are expressed in years.
  int ageAt(DateTime now) {
    var age = now.year - dateOfBirth.year;
    if (now.month < dateOfBirth.month ||
        (now.month == dateOfBirth.month && now.day < dateOfBirth.day)) {
      age--;
    }
    return age;
  }

  /// Reads the `service-donneurs` contract shape: `id`, `nom` + `prenom`,
  /// `poidsKg` as a number, and the contract blood-group value (`O_POS`).
  factory Donor.fromContract(Map<String, dynamic> json) => Donor(
    id: '${json['id']}',
    fullName: '${json['prenom'] ?? ''} ${json['nom'] ?? ''}'.trim(),
    cin: json['cin'] as String,
    dateOfBirth: DateTime.parse(json['dateNaissance'] as String),
    weightKg: (json['poidsKg'] as num).round(),
    bloodGroup:
        BloodGroup.fromApi(json['groupeSanguin'] as String) ?? BloodGroup.oPos,
    city: json['ville'] as String,
    phone: json['telephone'] as String,
    premierDon: json['premierDon'] as bool? ?? false,
  );

  factory Donor.fromJson(Map<String, dynamic> json) => Donor(
    id: json['id'] as String,
    fullName: json['nomComplet'] as String,
    cin: json['cin'] as String,
    dateOfBirth: DateTime.parse(json['dateNaissance'] as String),
    weightKg: json['poidsKg'] as int,
    bloodGroup:
        BloodGroup.fromApi(json['groupeSanguin'] as String) ?? BloodGroup.oPos,
    city: json['ville'] as String,
    phone: json['telephone'] as String,
    premierDon: json['premierDon'] as bool? ?? false,
  );
}
