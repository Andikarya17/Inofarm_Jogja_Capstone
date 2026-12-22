<?php

use App\Domain\Contracts\DomainFailure;
use App\Http\Middleware\FinanceManager;
use App\Http\Middleware\FinanceSession;
use App\Http\Middleware\PayloadLimit;
use App\Support\TestDatabaseGuard;
use Illuminate\Auth\AuthenticationException;
use Illuminate\Database\Eloquent\ModelNotFoundException;
use Illuminate\Foundation\Application;
use Illuminate\Foundation\Configuration\Exceptions;
use Illuminate\Foundation\Configuration\Middleware;
use Illuminate\Http\Request;
use Illuminate\Support\Str;
use Illuminate\Validation\ValidationException;
use Symfony\Component\HttpKernel\Exception\HttpException;
use Symfony\Component\HttpKernel\Exception\HttpExceptionInterface;

// One id per request: the log line and the answer must carry the same one, or a reported code finds nothing.
$requestId = function (): string {
    $attributes = request()->attributes;
    if (! $attributes->has('request_id')) {
        $attributes->set('request_id', (string) Str::uuid());
    }

    return $attributes->get('request_id');
};

$app = Application::configure(basePath: dirname(__DIR__))
    ->withRouting(
        api: __DIR__.'/../routes/api.php',
        commands: __DIR__.'/../routes/console.php',
        health: '/up',
    )
    ->withMiddleware(function (Middleware $middleware): void {
        // Retry identity is based on the exact validated wire strings, including empty/whitespace notes.
        $middleware->trimStrings(except: [fn (Request $request) => $request->is('api/v2/*')]);
        $middleware->convertEmptyStringsToNull(except: [fn (Request $request) => $request->is('api/v2/*')]);
        $middleware->alias(['finance-session' => FinanceSession::class, 'finance-manager' => FinanceManager::class]);
        $middleware->api(prepend: [PayloadLimit::class]);
        // There is no web login page: a guest is never redirected, so auth throws and the handler below answers 401 JSON.
        $middleware->redirectGuestsTo(fn () => null);
    })
    ->withExceptions(function (Exceptions $exceptions) use ($requestId): void {
        $exceptions->context(fn () => ['request_id' => $requestId()]);
        // Laravel logs no HttpException, but a DomainFailure with status 500 means broken data and must be traceable.
        $exceptions->stopIgnoring(HttpException::class);
        $exceptions->dontReportWhen(fn (Throwable $e) => $e instanceof HttpExceptionInterface && $e->getStatusCode() < 500);
        $exceptions->render(function (Throwable $e, Request $request) use ($requestId) {
            if (! $request->is('api/v2/*')) {
                return null;
            }
            $status = match (true) {
                $e instanceof ValidationException => 422,
                $e instanceof AuthenticationException => 401,
                $e instanceof ModelNotFoundException => 404,
                $e instanceof HttpExceptionInterface => $e->getStatusCode(),
                default => 500,
            };
            $codes = [401 => 'authentication_required', 403 => 'access_denied', 404 => 'not_found', 409 => 'version_conflict', 413 => 'payload_too_large', 422 => 'validation_failed', 429 => 'rate_limited'];
            $message = $status >= 500 ? 'Server belum dapat memproses permintaan. Kode galat: '.substr($requestId(), 0, 8) : ($status === 401 ? 'Silakan masuk kembali dengan akun yang sama.' : $e->getMessage());

            return response()->json(['code' => $e instanceof DomainFailure ? $e->domainCode : ($codes[$status] ?? 'server_error'), 'message' => $message,
                'field_errors' => (object) ($e instanceof ValidationException ? $e->errors() : []),
                'request_id' => $requestId(), 'reasons' => $e instanceof DomainFailure && $e->reasons !== null ? $e->reasons : [$message],
                ...($e instanceof DomainFailure ? ['current_version' => $e->currentVersion, 'current_data' => $e->currentData] : [])], $status,
                $e instanceof HttpExceptionInterface ? $e->getHeaders() : []);
        });
        $exceptions->shouldRenderJsonWhen(
            fn (Request $request) => $request->is('api/*') || $request->expectsJson(),
        );
    })->create();

TestDatabaseGuard::install($app);

return $app;
