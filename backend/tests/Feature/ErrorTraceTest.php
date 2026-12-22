<?php

namespace Tests\Feature;

use App\Domain\Contracts\DomainFailure;
use Illuminate\Log\Events\MessageLogged;
use Illuminate\Support\Facades\Event;
use Illuminate\Support\Facades\Route;
use RuntimeException;
use Tests\TestCase;

/** 22 Dec 2026: the code a user reports must lead to the log line of that failure. */
class ErrorTraceTest extends TestCase
{
    public function test_a_server_error_shows_the_code_that_is_in_the_log(): void
    {
        $logged = [];
        Event::listen(MessageLogged::class, function (MessageLogged $event) use (&$logged) { $logged[] = $event->context['request_id'] ?? null; });
        Route::get('api/v2/_crash', fn () => throw new RuntimeException('secret detail'));
        Route::get('api/v2/_broken', fn () => throw new DomainFailure('broken', 'secret detail', 500));
        Route::get('api/v2/_refused', fn () => throw new DomainFailure('refused', 'Ditolak.', 422));

        foreach (['_crash', '_broken'] as $i => $path) {
            $body = $this->getJson('/api/v2/'.$path)->assertStatus(500)->assertDontSee('secret detail')->json();
            $this->assertCount($i + 1, $logged);
            $this->assertSame($body['request_id'], $logged[$i]);
            $this->assertSame('Server belum dapat memproses permintaan. Kode galat: '.substr($body['request_id'], 0, 8), $body['message']);
        }
        $this->assertNotSame($logged[0], $logged[1]);

        $this->getJson('/api/v2/_refused')->assertStatus(422)->assertJsonPath('message', 'Ditolak.');
        $this->assertCount(2, $logged);
    }
}
