import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/auth/auth_providers.dart';
import '../../core/config/app_config.dart';
import '../../core/constants/app_role.dart';
import '../../features/admin/presentation/screens/admin_stock_screen.dart';
import '../../features/admin/presentation/screens/stock_thresholds_screen.dart';
import '../../features/auth/presentation/screens/login_screen.dart';
import '../../features/centre/presentation/screens/donation_board_screen.dart';
import '../../features/centre/presentation/screens/donation_visit_screen.dart';
import '../../features/centre/presentation/screens/record_deferral_screen.dart';
import '../../features/centre/presentation/screens/slot_management_screen.dart';
import '../../features/centre/presentation/screens/today_screen.dart';
import '../../features/donor/presentation/screens/book_slot_screen.dart';
import '../../features/donor/presentation/screens/eligibility_screen.dart';
import '../../features/donor/presentation/screens/move_appointment_screen.dart';
import '../../features/donor/presentation/screens/my_appointments_screen.dart';
import '../../features/donor/presentation/screens/my_certificates_screen.dart';
import '../../features/donor/presentation/screens/open_appeals_screen.dart';
import '../../features/donor/presentation/screens/register_donor_screen.dart';
import '../../features/donor/presentation/screens/verify_certificate_screen.dart';
import '../../features/hospital/presentation/screens/hospital_appeals_screen.dart';
import '../../features/hospital/presentation/screens/new_request_screen.dart';
import '../../features/hospital/presentation/screens/request_detail_screen.dart';
import '../../features/hospital/presentation/screens/requests_list_screen.dart';
import '../../features/hospital/presentation/screens/stock_dashboard_screen.dart';
import '../../shared/layouts/app_shell.dart';

/// Every route points at a real screen. There is no placeholder branch: the
/// review of S1-03/S1-06 requires the stock route to be reachable, so the donor
/// "Stock" item reuses the live dashboard (H4) under the donor shell.
///
/// In mock mode the app opens on the donor area with the role switcher. In live
/// mode (`USE_MOCKS=false`) `/login` is the only way in: the token decides the
/// branch, and a signed-in role may only open its own area (admin excepted).
final routerProvider = Provider<GoRouter>((ref) {
  // The router is built once. Sign-in and sign-out wake it through a
  // ChangeNotifier, so the login form keeps its error message while the
  // redirect runs (rebuilding the router would recreate that screen).
  final refresh = _RouterRefresh();
  ref.onDispose(refresh.dispose);
  ref.listen(authProvider, (_, _) => refresh.ping());

  return GoRouter(
    initialLocation: AppConfig.useMocks ? '/donor/appeals' : '/login',
    refreshListenable: refresh,
    redirect: (context, state) {
      final session = ref.read(authProvider);
      final atLogin = state.matchedLocation == '/login';

      // Demo mode: every area stays reachable from the role switcher, so a
      // demo sign-in only has to leave /login.
      if (AppConfig.useMocks) {
        if (session.isSignedIn && atLogin) return session.role.rootPath;
        return null;
      }

      // Donor self-service is public on the Gateway (`POST /donneurs`), and
      // eligibility is computed locally, so these two open without a token.
      final publicDonor =
          state.matchedLocation == '/donor/register' ||
          state.matchedLocation == '/donor/eligibility';

      if (!session.isSignedIn) {
        if (atLogin || publicDonor) return null;
        return '/login';
      }
      if (atLogin) return session.role.rootPath;
      if (!session.role.canAccess(roleFromLocation(state.matchedLocation))) {
        return session.role.rootPath;
      }
      return null;
    },
    routes: [
      GoRoute(
        path: '/login',
        builder: (context, state) => const LoginScreen(),
      ),
      ShellRoute(
        builder: (context, state, child) =>
            AppShell(location: state.uri.path, child: child),
        routes: [
        // Donor
        GoRoute(
          path: '/donor/appeals',
          builder: (context, state) => const OpenAppealsScreen(),
        ),
        GoRoute(
          path: '/donor/register',
          builder: (context, state) => const RegisterDonorScreen(),
        ),
        GoRoute(
          path: '/donor/eligibility',
          builder: (context, state) => const EligibilityScreen(),
        ),
        GoRoute(
          path: '/donor/book',
          builder: (context, state) => const BookSlotScreen(),
        ),
        GoRoute(
          path: '/donor/appointments/move',
          builder: (context, state) => const MoveAppointmentScreen(),
        ),
        GoRoute(
          path: '/donor/appointments',
          builder: (context, state) => const MyAppointmentsScreen(),
        ),
        GoRoute(
          path: '/donor/certificates',
          builder: (context, state) => const MyCertificatesScreen(),
        ),
        GoRoute(
          path: '/donor/verify',
          builder: (context, state) => const VerifyCertificateScreen(),
        ),
        GoRoute(
          path: '/donor/stock',
          builder: (context, state) => const StockDashboardScreen(),
        ),
        // Centre staff
        GoRoute(
          path: '/centre/today',
          builder: (context, state) => const TodayScreen(),
        ),
        GoRoute(
          path: '/centre/board',
          builder: (context, state) => const DonationBoardScreen(),
        ),
        GoRoute(
          path: '/centre/visits/:id',
          builder: (context, state) => const DonationVisitScreen(),
        ),
        GoRoute(
          path: '/centre/deferrals/new',
          builder: (context, state) => const RecordDeferralScreen(),
        ),
        GoRoute(
          path: '/centre/slots',
          builder: (context, state) => const SlotManagementScreen(),
        ),
        // Hospital
        GoRoute(
          path: '/hospital/requests/new',
          builder: (context, state) => const NewRequestScreen(),
        ),
        GoRoute(
          path: '/hospital/requests/:id',
          builder: (context, state) =>
              RequestDetailScreen(id: state.pathParameters['id'] ?? ''),
        ),
        GoRoute(
          path: '/hospital/requests',
          builder: (context, state) => const RequestsListScreen(),
        ),
        GoRoute(
          path: '/hospital/appeals',
          builder: (context, state) => const HospitalAppealsScreen(),
        ),
        GoRoute(
          path: '/hospital/stock',
          builder: (context, state) => const StockDashboardScreen(),
        ),
        // Admin
        GoRoute(
          path: '/admin/thresholds',
          builder: (context, state) => const StockThresholdsScreen(),
        ),
        GoRoute(
          path: '/admin/stock',
          builder: (context, state) => const AdminStockScreen(),
        ),
        ],
      ),
    ],
  );
});

/// Wakes the router when the session changes, without rebuilding it.
class _RouterRefresh extends ChangeNotifier {
  void ping() => notifyListeners();
}
