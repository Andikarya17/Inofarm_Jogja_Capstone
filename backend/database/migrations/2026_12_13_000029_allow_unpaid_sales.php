<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Support\Facades\DB;

return new class extends Migration
{
    public function up(): void
    {
        $this->replaceState('sale_paid_state', 'sale_payment_state', "payment_status IN ('paid','unpaid')");
    }

    public function down(): void
    {
        if (DB::table('sales')->where('payment_status', 'unpaid')->exists()) {
            throw new RuntimeException('Masih ada riwayat penjualan belum lunas.');
        }
        $this->replaceState('sale_payment_state', 'sale_paid_state', "payment_status = 'paid'");
    }

    private function replaceState(string $old, string $new, string $status): void
    {
        DB::statement("ALTER TABLE sales DROP CHECK $old, ADD CONSTRAINT $new CHECK (
            $status AND currency = 'IDR' AND record_state IN ('active','cancelled')
            AND total_amount >= 0 AND total_weight_kg > 0 AND exact_total >= 0)");
    }
};
