<?php

namespace Tests\Feature;

use Illuminate\Support\Facades\DB;
use Tests\TestCase;

class HealthTest extends TestCase
{
    public function test_up_reports_database_failure(): void
    {
        $this->getJson('/up')->assertOk()->assertJsonPath('status', 'up');
        $connection = config('database.default');
        $original = config('database.connections.'.$connection);
        try {
            config(['database.connections.'.$connection => [...$original, 'host' => '127.0.0.1', 'port' => 1]]);
            DB::purge($connection);
            $this->getJson('/up')->assertStatus(500)->assertJsonPath('status', 'down');
        } finally {
            DB::purge($connection);
            config(['database.connections.'.$connection => $original]);
        }
    }
}
