<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Support\Facades\DB;

return new class extends Migration
{
    public function up(): void
    {
        DB::statement("ALTER TABLE sales ADD down_payment DECIMAL(20,2) NULL,
            ADD CONSTRAINT sale_down_payment CHECK (down_payment IS NULL OR
                (payment_status = 'unpaid' AND down_payment > 0 AND down_payment < total_amount AND payment_method IS NOT NULL))");
    }

    public function down(): void
    {
        if (DB::table('sales')->whereNotNull('down_payment')->exists()) {
            throw new RuntimeException('Masih ada riwayat DP penjualan.');
        }
        DB::statement('ALTER TABLE sales DROP CHECK sale_down_payment, DROP COLUMN down_payment');
    }
};
