import 'package:blood_network/core/errors/api_error.dart';
import 'package:blood_network/core/network/api_client.dart';
import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';

Dio _respondUnauthorized() {
  final dio = Dio();
  dio.interceptors.add(
    InterceptorsWrapper(
      onRequest: (options, handler) {
        handler.resolve(
          Response<Object?>(
            requestOptions: options,
            statusCode: 401,
            data: {'message': 'TOKEN_EXPIRED'},
          ),
        );
      },
    ),
  );
  return dio;
}

void main() {
  test('an authenticated 401 clears the session and remains an ApiError', () async {
    var expired = false;
    final client = ApiClient(
      dio: _respondUnauthorized(),
      baseUrl: 'https://example.invalid',
      token: 'expired-token',
      onUnauthorized: () => expired = true,
    );

    await expectLater(
      client.get('/protected'),
      throwsA(
        isA<ApiError>()
            .having((error) => error.status, 'status', 401)
            .having((error) => error.message, 'message', 'TOKEN_EXPIRED'),
      ),
    );
    expect(expired, isTrue);
  });

  test('an unauthenticated 401 does not clear a session', () async {
    var expired = false;
    final client = ApiClient(
      dio: _respondUnauthorized(),
      baseUrl: 'https://example.invalid',
      onUnauthorized: () => expired = true,
    );

    await expectLater(client.get('/public'), throwsA(isA<ApiError>()));
    expect(expired, isFalse);
  });
}
