import 'dart:convert';
import 'dart:async';

import 'package:dio/dio.dart';

import '../config/app_config.dart';
import '../errors/api_error.dart';

/// The one HTTP client every resource client uses (step S1-02).
///
/// It owns the base URL, the timeouts, the bearer token and the translation of
/// every failure into the app's [ApiError], so no screen or repository builds
/// its own request. Timeouts are mandatory (review P0): a call can never hang.
///
/// Tests subclass it and override [get] / [post] / [patch], so a repository can
/// be checked without a network.
class ApiClient {
  ApiClient({Dio? dio, String? baseUrl, this.token, this.onUnauthorized})
    : baseUrl = baseUrl ?? AppConfig.apiBaseUrl,
      _dio = dio ?? Dio();

  final String baseUrl;
  final Dio _dio;

  /// Kept in memory only (S1-09); sending it is the client's job.
  String? token;

  /// Called when an authenticated request is rejected with 401.
  ///
  /// The app uses this to clear its in-memory session. The failed request still
  /// throws [ApiError], so screens can show their usual error state as routing
  /// sends the user back to sign in.
  final void Function()? onUnauthorized;

  Map<String, String> _headers({String accept = 'application/json'}) => {
    'Accept': accept,
    if (token != null) 'Authorization': 'Bearer $token',
  };

  Future<Object?> get(
    String path, {
    Map<String, dynamic>? query,
    String accept = 'application/json',
  }) => _send('GET', path, query: query, accept: accept);

  /// Authenticated SSE feed for stock updates. The caller cancels this stream
  /// when its screen is disposed or the selected place changes.
  Stream<Map<String, dynamic>> stockEvents(String lieuId) async* {
    try {
      final response = await _dio.get<ResponseBody>(
        '$baseUrl/api/v1/stock/niveaux/flux',
        queryParameters: {'lieuId': lieuId},
        options: Options(
          responseType: ResponseType.stream,
          headers: _headers(accept: 'text/event-stream'),
          connectTimeout: AppConfig.connectTimeout,
          receiveTimeout: Duration.zero,
          sendTimeout: AppConfig.connectTimeout,
        ),
      );
      final body = response.data;
      if (body == null) {
        throw const ApiError(status: 503, message: 'STOCK_STREAM_EMPTY');
      }

      var data = <String>[];
      await for (final line
          in body.stream
              .cast<List<int>>()
              .transform(utf8.decoder)
              .transform(const LineSplitter())) {
        if (line.isEmpty) {
          if (data.isNotEmpty) {
            final decoded = jsonDecode(data.join('\\n'));
            if (decoded is Map) {
              yield Map<String, dynamic>.from(decoded);
            }
            data = <String>[];
          }
        } else if (line.startsWith('data:')) {
          data.add(line.substring(5).trimLeft());
        }
      }
    } on DioException catch (error) {
      _expireSessionIfUnauthorized(error.response?.statusCode);
      throw _asApiError(
        error.response?.statusCode ?? _statusFor(error.type),
        error.response?.data,
        fallback: error.message,
      );
    } on FormatException catch (error) {
      throw ApiError(
        status: 503,
        message: 'Invalid stock event: ${error.message}',
      );
    }
  }

  Future<Object?> post(String path, {Object? body}) =>
      _send('POST', path, body: body);

  Future<Object?> patch(String path, {Object? body}) =>
      _send('PATCH', path, body: body);

  Future<Object?> put(String path, {Object? body}) =>
      _send('PUT', path, body: body);

  Future<Object?> delete(String path) => _send('DELETE', path);

  /// The certificate PDF (`Accept: application/pdf`).
  Future<List<int>> getBytes(
    String path, {
    String accept = 'application/pdf',
  }) async {
    try {
      final response = await _dio.request<List<int>>(
        '$baseUrl$path',
        options: Options(
          method: 'GET',
          headers: _headers(accept: accept),
          responseType: ResponseType.bytes,
          connectTimeout: AppConfig.connectTimeout,
          receiveTimeout: AppConfig.receiveTimeout,
          sendTimeout: AppConfig.connectTimeout,
        ),
      );
      return response.data ?? const <int>[];
    } on DioException catch (error) {
      _expireSessionIfUnauthorized(error.response?.statusCode);
      throw _asApiError(
        error.response?.statusCode ?? _statusFor(error.type),
        error.response?.data,
        fallback: error.message,
      );
    }
  }

  Future<Object?> _send(
    String method,
    String path, {
    Object? body,
    Map<String, dynamic>? query,
    String accept = 'application/json',
  }) async {
    try {
      final response = await _dio.request<Object?>(
        '$baseUrl$path',
        data: body,
        queryParameters: query,
        options: Options(
          method: method,
          headers: _headers(accept: accept),
          responseType: ResponseType.json,
          connectTimeout: AppConfig.connectTimeout,
          receiveTimeout: AppConfig.receiveTimeout,
          sendTimeout: AppConfig.connectTimeout,
          validateStatus: (status) => status != null && status < 500,
        ),
      );
      final status = response.statusCode ?? 0;
      if (status >= 400) {
        _expireSessionIfUnauthorized(status);
        throw _asApiError(status, response.data);
      }
      return response.data;
    } on DioException catch (error) {
      throw _asApiError(
        error.response?.statusCode ?? _statusFor(error.type),
        error.response?.data,
        fallback: error.message,
      );
    }
  }

  void _expireSessionIfUnauthorized(int? status) {
    if (status == 401 && token != null) onUnauthorized?.call();
  }

  /// A timeout is a 504; anything else that never reached a service is a 503.
  int _statusFor(DioExceptionType type) => switch (type) {
    DioExceptionType.connectionTimeout ||
    DioExceptionType.sendTimeout ||
    DioExceptionType.receiveTimeout => 504,
    _ => 503,
  };

  ApiError _asApiError(int status, Object? data, {String? fallback}) {
    var payload = data;
    if (payload is String) {
      try {
        payload = jsonDecode(payload);
      } on FormatException {
        // Keep the raw body as the message fallback.
      }
    }

    var message = fallback ?? 'The service did not answer.';
    final fieldErrors = <String, String>{};
    if (payload is Map) {
      final rawMessage = payload['message'] ?? payload['error'];
      if (rawMessage != null) message = rawMessage.toString();
      final rawFields = payload['fieldErrors'] ?? payload['errors'];
      if (rawFields is Map) {
        rawFields.forEach((key, value) {
          if (value is String) {
            fieldErrors['$key'] = value;
          } else if (value is List && value.isNotEmpty) {
            fieldErrors['$key'] = '${value.first}';
          }
        });
      }
    }
    return ApiError(status: status, message: message, fieldErrors: fieldErrors);
  }
}
