<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    /** Beranda and the all-greenhouse list read newest first; without this MySQL sorts every activity. */
    public function up(): void
    {
        Schema::table('activities', fn (Blueprint $table) => $table->index(['occurred_at', 'id'], 'activities_recent'));
    }

    public function down(): void
    {
        Schema::table('activities', fn (Blueprint $table) => $table->dropIndex('activities_recent'));
    }
};
