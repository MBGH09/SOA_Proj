import '../config/app_config.dart';
import '../../data/models/blood_group.dart';

/// Form rules for donor registration.
///
/// Wording is plain language: no rule ids, no HTTP codes (study §8).
abstract final class DonorValidators {
  static final RegExp _name = RegExp(r"^[A-Za-zÀ-ÿ][A-Za-zÀ-ÿ' \-]{2,59}$");
  static final RegExp _cin = RegExp(r'^\d{8}$');
  static final RegExp _phone = RegExp(r'^(\+216)?\d{8}$');

  static String? fullName(String? value) {
    final name = value?.trim() ?? '';
    if (name.isEmpty) return 'Enter your full name.';
    if (!_name.hasMatch(name)) {
      return 'Use letters only, as written on your ID card.';
    }
    return null;
  }

  static String? cin(String? value) {
    final raw = (value ?? '').replaceAll(RegExp(r'\s'), '');
    if (raw.isEmpty) return 'Enter your ID card number.';
    if (!_cin.hasMatch(raw)) return 'The ID number is 8 digits.';
    return null;
  }

  /// Age must be between 18 and 70 (rule R1).
  ///
  /// The first-donation rule (R2) is not a form error: a first-time donor over
  /// 65 can still register for a physician review, and eligibility answers
  /// `NON_ELIGIBLE` with `PREMIER_DON_APRES_65`. Only the hard age window of
  /// R1 is checked here.
  static String? dateOfBirth(DateTime? value, {DateTime? now}) {
    if (value == null) return 'Choose your date of birth.';
    final today = now ?? DateTime.now();
    if (value.isAfter(today)) return 'The date cannot be in the future.';
    final age = _ageAt(value, today);
    if (age < 18) return 'You must be at least 18 to donate.';
    if (age > AppConfig.ageMax) {
      return 'Donations are accepted up to ${AppConfig.ageMax} years old.';
    }
    return null;
  }

  /// Minimum 50 kg (rule R3).
  static String? weight(String? value) {
    final raw = (value ?? '').trim();
    if (raw.isEmpty) return 'Enter your weight.';
    final kg = int.tryParse(raw);
    if (kg == null) return 'Enter your weight in whole kilograms.';
    if (kg < 50) return 'Donors must weigh at least 50 kg.';
    if (kg > 250) return 'Check the weight you entered.';
    return null;
  }

  static String? bloodGroup(BloodGroup? value) =>
      value == null ? 'Choose your blood group.' : null;

  /// The password chosen at registration. It is what the donor types with
  /// their CIN to sign in, so it must be at least 8 characters; the contract
  /// and BCrypt cap it at 72.
  static String? password(String? value) {
    final raw = value ?? '';
    if (raw.isEmpty) return 'Choose a password.';
    if (raw.length < 8) return 'Use at least 8 characters.';
    if (raw.length > 72) return 'Use 72 characters or fewer.';
    return null;
  }

  /// The confirmation field must repeat the password exactly.
  static String? passwordConfirmation(String? value, String? password) {
    if ((value ?? '').isEmpty) return 'Repeat your password.';
    if (value != password) return 'The two passwords do not match.';
    return null;
  }

  static String? city(String? value) {
    final city = value?.trim() ?? '';
    if (city.isEmpty) return 'Enter your city.';
    if (city.length < 2) return 'Enter your city.';
    return null;
  }

  /// Tunisian mobile or landline number, with or without the +216 prefix.
  static String? phone(String? value) {
    final raw = (value ?? '').replaceAll(RegExp(r'[\s\-]'), '');
    if (raw.isEmpty) return 'Enter your phone number.';
    if (!_phone.hasMatch(raw)) return 'Enter 8 digits, for example 92 445 210.';
    return null;
  }

  static int _ageAt(DateTime birth, DateTime now) {
    var age = now.year - birth.year;
    if (now.month < birth.month ||
        (now.month == birth.month && now.day < birth.day)) {
      age--;
    }
    return age;
  }
}
