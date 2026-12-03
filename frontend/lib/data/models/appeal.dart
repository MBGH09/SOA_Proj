enum AppealLevel { open, critical }

/// A public appeal for one blood group + component at a place.
///
/// The mock fixtures carry a target and a booked count; the live contract
/// (`AppelDon`) carries the group, the component, the target centre and the
/// opening date only, so [donorsNeeded] and [donorsBooked] stay null there.
class Appeal {
  const Appeal({
    required this.id,
    required this.bloodGroup,
    required this.bloodGroupLabel,
    required this.component,
    required this.place,
    required this.openedLabel,
    this.donorsNeeded,
    this.donorsBooked,
    this.level = AppealLevel.open,
    this.status = 'OUVERT',
  });

  final String id;
  final String bloodGroup;
  final String bloodGroupLabel;
  final String component;
  final String place;
  final String openedLabel;
  final int? donorsNeeded;
  final int? donorsBooked;
  final AppealLevel level;

  /// `OUVERT` or `FERME` (`StatutAppelDon`).
  final String status;

  bool get isCritical => level == AppealLevel.critical;
  bool get isOpen => status == 'OUVERT';

  String get metaLine {
    final needed = donorsNeeded == null ? '' : ' · $donorsNeeded donors needed';
    final booked = donorsBooked == null ? '' : ' · $donorsBooked booked';
    return '$openedLabel$needed$booked';
  }

  Appeal copyWith({int? donorsNeeded, int? donorsBooked, String? status}) =>
      Appeal(
        id: id,
        bloodGroup: bloodGroup,
        bloodGroupLabel: bloodGroupLabel,
        component: component,
        place: place,
        openedLabel: openedLabel,
        donorsNeeded: donorsNeeded ?? this.donorsNeeded,
        donorsBooked: donorsBooked ?? this.donorsBooked,
        level: level,
        status: status ?? this.status,
      );

  factory Appeal.fromJson(Map<String, dynamic> json) {
    return Appeal(
      id: json['id'] as String,
      bloodGroup: json['bloodGroup'] as String,
      bloodGroupLabel: json['bloodGroupLabel'] as String,
      component: json['component'] as String,
      place: json['place'] as String,
      openedLabel: json['openedLabel'] as String,
      donorsNeeded: json['donorsNeeded'] as int?,
      donorsBooked: json['donorsBooked'] as int?,
      level: json['level'] == 'critical'
          ? AppealLevel.critical
          : AppealLevel.open,
      status: json['status'] as String? ?? 'OUVERT',
    );
  }
}
