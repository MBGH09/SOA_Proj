import 'dart:convert';

import 'package:flutter/services.dart' show rootBundle;

import '../../core/errors/api_error.dart';
import '../models/appeal.dart';
import '../models/blood_component.dart';
import '../models/blood_group.dart';
import '../repositories/appeal_repository.dart';

/// In-memory backend for the appeals screens.
///
/// The first read loads the fixture once; opening and closing mutate that list
/// so the donor list and the hospital screen stay in step during a demo.
class MockAppealRepository implements AppealRepository {
  MockAppealRepository();

  List<Appeal>? _appeals;

  Future<List<Appeal>> _load() async {
    final cached = _appeals;
    if (cached != null) return cached;

    await Future<void>.delayed(const Duration(milliseconds: 300));
    final raw = await rootBundle.loadString(
      'lib/data/mock/fixtures/appeals.json',
    );
    final decoded = jsonDecode(raw) as List<dynamic>;
    final appeals = decoded
        .map((item) => Appeal.fromJson(item as Map<String, dynamic>))
        .toList();
    _appeals = appeals;
    return appeals;
  }

  @override
  Future<List<Appeal>> fetchOpenAppeals() async {
    final all = await _load();
    return all.where((appeal) => appeal.isOpen).toList(growable: false);
  }

  @override
  Future<List<Appeal>> fetchAppeals({String? status}) async {
    final all = await _load();
    if (status == null || status.isEmpty) {
      return List<Appeal>.unmodifiable(all);
    }
    return all
        .where((appeal) => appeal.status == status)
        .toList(growable: false);
  }

  @override
  Future<Appeal> open({
    required BloodGroup bloodGroup,
    required BloodComponent component,
    String? centreId,
  }) async {
    final all = await _load();
    final centre = centreId?.trim();
    final appeal = Appeal(
      id: 'APL-${DateTime.now().millisecondsSinceEpoch}',
      bloodGroup: bloodGroup.code,
      bloodGroupLabel: bloodGroup.label,
      component: component.label,
      place: centre == null || centre.isEmpty ? 'National network' : centre,
      openedLabel: 'Opened just now',
    );
    all.insert(0, appeal);
    return appeal;
  }

  @override
  Future<Appeal> close(String id) async {
    final all = await _load();
    final index = all.indexWhere((appeal) => appeal.id == id);
    if (index < 0) {
      throw const ApiError(status: 404, message: 'APPEAL_NOT_FOUND');
    }
    final closed = all[index].copyWith(status: 'FERME');
    all[index] = closed;
    return closed;
  }
}
