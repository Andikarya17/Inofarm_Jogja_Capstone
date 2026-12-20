<?php

namespace Tests\Feature;

use App\Models\User;
use Illuminate\Support\Facades\DB;
use Tests\FinanceTestCase;

/** An account made by mistake can be deleted until it has acted once; after that it can only be deactivated. */
class FinanceUserDeleteTest extends FinanceTestCase
{
    private function newAccount(array $ctx, string $role = 'worker'): array
    {
        $op = $this->operation('users', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Akun salah buat', 'role' => $role,
            'email' => $role.'-salah@example.invalid', 'password' => 'synthetic-test-password']);

        return $this->postJson('/api/v2/users', $op)->assertCreated()->json('data');
    }

    private function listed(array $ctx, string $publicId): ?array
    {
        return collect($this->getJson('/api/v2/users?all_accounts=1&greenhouse_id='.$ctx['gh']['id'])->assertOk()->json('data'))
            ->firstWhere('id', $publicId);
    }

    private function deleteAccount(array $ctx, string $publicId, int $version)
    {
        return $this->postJson('/api/v2/users/'.$publicId.'/delete',
            $this->operation('users', ['greenhouse_id' => $ctx['gh']['id']], 'delete', $publicId, $version));
    }

    public function test_both_roles_can_be_managed_without_a_greenhouse(): void
    {
        $this->asUser($this->account());
        $this->getJson('/api/v2/users?for_assignment=1')->assertUnprocessable();
        foreach (['manager', 'worker'] as $role) {
            $create = $this->operation('users', ['name' => 'Akun baru', 'email' => $role.'@example.invalid',
                'role' => $role, 'password' => 'synthetic-test-password']);
            $id = $create['entity_id'];
            $this->postJson('/api/v2/users', $create)->assertCreated()->assertJsonPath('data.role', $role);
            $this->getJson('/api/v2/users?all_accounts=1')->assertOk()->assertJsonFragment(['id' => $id]);
            $this->assertDatabaseMissing('greenhouse_assignments', ['user_id' => User::where('public_id', $id)->value('id')]);
            $update = $this->operation('users', ['name' => 'Nama baru', 'email' => 'baru-'.$role.'@example.invalid',
                'role' => $role, 'active' => true], 'update', $id, 1);
            $this->patchJson('/api/v2/users/'.$id, $update)->assertOk()->assertJsonPath('data.name', 'Nama baru')
                ->assertJsonPath('data.email', 'baru-'.$role.'@example.invalid');
            $this->postJson('/api/v2/users/'.$id.'/delete', $this->operation('users', [], 'delete', $id, 2))
                ->assertOk()->assertJsonPath('data.deleted', true);
            $this->assertDatabaseMissing('users', ['public_id' => $id]);
        }
        $this->asUser($this->account('worker'))->getJson('/api/v2/users')->assertForbidden();
    }

    public function test_fresh_account_is_deletable_and_deleted(): void
    {
        $ctx = $this->context($this->account());
        $account = $this->newAccount($ctx);
        $user = User::where('public_id', $account['id'])->firstOrFail();
        $this->assertDatabaseMissing('greenhouse_assignments', ['user_id' => $user->id]);
        $user->createToken('synthetic-v2', ['finance-v2']);
        $this->assertTrue($this->listed($ctx, $account['id'])['deletable']);

        $this->deleteAccount($ctx, $account['id'], $account['version'])->assertOk()->assertJsonPath('data.deleted', true);

        $this->assertDatabaseMissing('users', ['id' => $user->id]);
        $this->assertSame(0, DB::table('greenhouse_assignments')->where('user_id', $user->id)->count());
        $this->assertSame(0, DB::table('personal_access_tokens')->where('tokenable_id', $user->id)->count());
        $this->assertSame('delete', DB::table('audit_logs')->where('entity_id', $account['id'])->orderByDesc('id')->value('action'));
        $this->assertNull($this->listed($ctx, $account['id']));
    }

    public function test_account_with_history_is_not_deletable(): void
    {
        $ctx = $this->context($this->account());
        $account = $this->newAccount($ctx, 'manager');
        $acting = User::where('public_id', $account['id'])->firstOrFail();
        $this->asUser($acting);
        $this->createMaster('varieties', ['greenhouse_id' => $ctx['gh']['id'], 'name' => 'Dibuat akun baru']);
        $this->asUser(User::where('id', '!=', $acting->id)->where('role', 'manager')->firstOrFail());

        $this->assertFalse($this->listed($ctx, $account['id'])['deletable']);
        $kinds = array_column($this->deleteAccount($ctx, $account['id'], $account['version'])->assertConflict()
            ->assertJsonPath('code', 'in_use')->json('reasons'), 'kind');
        $this->assertContains('audit_logs', $kinds);
        $this->assertDatabaseHas('users', ['id' => $acting->id]);
    }

    public function test_cannot_delete_self(): void
    {
        $manager = $this->account();
        $ctx = $this->context($manager);

        $this->assertFalse($this->listed($ctx, $manager->public_id)['deletable']);
        $this->deleteAccount($ctx, $manager->public_id, (int) $manager->fresh()->version)->assertUnprocessable()
            ->assertJsonPath('message', 'Anda tidak bisa menghapus akun sendiri.');
        $this->assertDatabaseHas('users', ['id' => $manager->id]);
    }
}
