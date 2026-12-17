package com.example.money.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.HeaderMap
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * Retrofit contract for Supabase PostgREST (`/rest/v1/`) matching
 * `DEXCALC_MONEY_MANAGER_ANDROID_API_CONTRACT.md` and live `money_*` tables.
 *
 * Security & Scope rules:
 * - Always pass `user_id=eq.<USER_UUID>` on reads & PATCHes in addition to Supabase RLS.
 * - Never issue HTTP DELETE; ledger deletes use soft-delete `deleted_at` via PATCH/upsert.
 * - Server-managed tables (`money_score_snapshots`, `money_insights`, `money_agent_actions`)
 *   are strictly read-only (`GET` only) in Phase 2.
 */
interface MoneySupabaseApi {

    // -------- Profiles (PK: user_id; no deleted_at) --------
    @GET("money_profiles")
    suspend fun getProfile(
        @HeaderMap headers: Map<String, String>,
        @Query("user_id") userIdFilter: String,
        @Query("updated_at") updatedAtFilter: String? = null,
        @Query("select") select: String = "*"
    ): Response<List<MoneyProfileDto>>

    @POST("money_profiles")
    suspend fun upsertProfiles(
        @HeaderMap headers: Map<String, String>,
        @Query("on_conflict") onConflict: String = "user_id",
        @Body body: List<MoneyProfileDto>
    ): Response<List<MoneyProfileDto>>

    // -------- Accounts --------
    @GET("money_accounts")
    suspend fun getAccounts(
        @HeaderMap headers: Map<String, String>,
        @Query("user_id") userIdFilter: String,
        @Query("updated_at") updatedAtFilter: String? = null,
        @Query("select") select: String = "*",
        @Query("order") order: String = "updated_at.asc",
        @Query("limit") limit: Int = 200,
        @Query("offset") offset: Int = 0
    ): Response<List<MoneyAccountDto>>

    @POST("money_accounts")
    suspend fun upsertAccounts(
        @HeaderMap headers: Map<String, String>,
        @Query("on_conflict") onConflict: String = "id",
        @Body body: List<MoneyAccountDto>
    ): Response<List<MoneyAccountDto>>

    @PATCH("money_accounts")
    suspend fun patchAccountSoftDelete(
        @HeaderMap headers: Map<String, String>,
        @Query("id") idFilter: String,
        @Query("user_id") userIdFilter: String,
        @Body body: MoneySoftDeletePatchDto
    ): Response<List<MoneyAccountDto>>

    // -------- Categories --------
    @GET("money_categories")
    suspend fun getCategories(
        @HeaderMap headers: Map<String, String>,
        @Query("user_id") userIdFilter: String,
        @Query("updated_at") updatedAtFilter: String? = null,
        @Query("select") select: String = "*",
        @Query("order") order: String = "updated_at.asc",
        @Query("limit") limit: Int = 200,
        @Query("offset") offset: Int = 0
    ): Response<List<MoneyCategoryDto>>

    @POST("money_categories")
    suspend fun upsertCategories(
        @HeaderMap headers: Map<String, String>,
        @Query("on_conflict") onConflict: String = "id",
        @Body body: List<MoneyCategoryDto>
    ): Response<List<MoneyCategoryDto>>

    @PATCH("money_categories")
    suspend fun patchCategorySoftDelete(
        @HeaderMap headers: Map<String, String>,
        @Query("id") idFilter: String,
        @Query("user_id") userIdFilter: String,
        @Body body: MoneySoftDeletePatchDto
    ): Response<List<MoneyCategoryDto>>

    // -------- Goals --------
    @GET("money_goals")
    suspend fun getGoals(
        @HeaderMap headers: Map<String, String>,
        @Query("user_id") userIdFilter: String,
        @Query("updated_at") updatedAtFilter: String? = null,
        @Query("select") select: String = "*",
        @Query("order") order: String = "updated_at.asc",
        @Query("limit") limit: Int = 200,
        @Query("offset") offset: Int = 0
    ): Response<List<MoneyGoalDto>>

    @POST("money_goals")
    suspend fun upsertGoals(
        @HeaderMap headers: Map<String, String>,
        @Query("on_conflict") onConflict: String = "id",
        @Body body: List<MoneyGoalDto>
    ): Response<List<MoneyGoalDto>>

    @PATCH("money_goals")
    suspend fun patchGoalSoftDelete(
        @HeaderMap headers: Map<String, String>,
        @Query("id") idFilter: String,
        @Query("user_id") userIdFilter: String,
        @Body body: MoneySoftDeletePatchDto
    ): Response<List<MoneyGoalDto>>

    // -------- Subscriptions --------
    @GET("money_subscriptions")
    suspend fun getSubscriptions(
        @HeaderMap headers: Map<String, String>,
        @Query("user_id") userIdFilter: String,
        @Query("updated_at") updatedAtFilter: String? = null,
        @Query("select") select: String = "*",
        @Query("order") order: String = "updated_at.asc",
        @Query("limit") limit: Int = 200,
        @Query("offset") offset: Int = 0
    ): Response<List<MoneySubscriptionDto>>

    @POST("money_subscriptions")
    suspend fun upsertSubscriptions(
        @HeaderMap headers: Map<String, String>,
        @Query("on_conflict") onConflict: String = "id",
        @Body body: List<MoneySubscriptionDto>
    ): Response<List<MoneySubscriptionDto>>

    @PATCH("money_subscriptions")
    suspend fun patchSubscriptionSoftDelete(
        @HeaderMap headers: Map<String, String>,
        @Query("id") idFilter: String,
        @Query("user_id") userIdFilter: String,
        @Body body: MoneySoftDeletePatchDto
    ): Response<List<MoneySubscriptionDto>>

    // -------- Transactions --------
    @GET("money_transactions")
    suspend fun getTransactions(
        @HeaderMap headers: Map<String, String>,
        @Query("user_id") userIdFilter: String,
        @Query("updated_at") updatedAtFilter: String? = null,
        @Query("select") select: String = "*",
        @Query("order") order: String = "updated_at.asc",
        @Query("limit") limit: Int = 200,
        @Query("offset") offset: Int = 0
    ): Response<List<MoneyTransactionDto>>

    @POST("money_transactions")
    suspend fun upsertTransactions(
        @HeaderMap headers: Map<String, String>,
        @Query("on_conflict") onConflict: String = "id",
        @Body body: List<MoneyTransactionDto>
    ): Response<List<MoneyTransactionDto>>

    @PATCH("money_transactions")
    suspend fun patchTransactionSoftDelete(
        @HeaderMap headers: Map<String, String>,
        @Query("id") idFilter: String,
        @Query("user_id") userIdFilter: String,
        @Body body: MoneySoftDeletePatchDto
    ): Response<List<MoneyTransactionDto>>

    // -------- Goal Contributions --------
    @GET("money_goal_contributions")
    suspend fun getGoalContributions(
        @HeaderMap headers: Map<String, String>,
        @Query("user_id") userIdFilter: String,
        @Query("updated_at") updatedAtFilter: String? = null,
        @Query("select") select: String = "*",
        @Query("order") order: String = "updated_at.asc",
        @Query("limit") limit: Int = 200,
        @Query("offset") offset: Int = 0
    ): Response<List<MoneyGoalContributionDto>>

    @POST("money_goal_contributions")
    suspend fun upsertGoalContributions(
        @HeaderMap headers: Map<String, String>,
        @Query("on_conflict") onConflict: String = "id",
        @Body body: List<MoneyGoalContributionDto>
    ): Response<List<MoneyGoalContributionDto>>

    @PATCH("money_goal_contributions")
    suspend fun patchGoalContributionSoftDelete(
        @HeaderMap headers: Map<String, String>,
        @Query("id") idFilter: String,
        @Query("user_id") userIdFilter: String,
        @Body body: MoneySoftDeletePatchDto
    ): Response<List<MoneyGoalContributionDto>>

    // -------- Check-ins --------
    @GET("money_checkins")
    suspend fun getCheckins(
        @HeaderMap headers: Map<String, String>,
        @Query("user_id") userIdFilter: String,
        @Query("updated_at") updatedAtFilter: String? = null,
        @Query("select") select: String = "*",
        @Query("order") order: String = "updated_at.asc",
        @Query("limit") limit: Int = 200,
        @Query("offset") offset: Int = 0
    ): Response<List<MoneyCheckinDto>>

    @POST("money_checkins")
    suspend fun upsertCheckins(
        @HeaderMap headers: Map<String, String>,
        @Query("on_conflict") onConflict: String = "id",
        @Body body: List<MoneyCheckinDto>
    ): Response<List<MoneyCheckinDto>>

    @PATCH("money_checkins")
    suspend fun patchCheckinSoftDelete(
        @HeaderMap headers: Map<String, String>,
        @Query("id") idFilter: String,
        @Query("user_id") userIdFilter: String,
        @Body body: MoneySoftDeletePatchDto
    ): Response<List<MoneyCheckinDto>>

    // -------- Server-managed read-only tables (Phase 2: GET ONLY) --------
    @GET("money_score_snapshots")
    suspend fun getLatestScoreSnapshot(
        @HeaderMap headers: Map<String, String>,
        @Query("user_id") userIdFilter: String,
        @Query("select") select: String = "*",
        @Query("order") order: String = "as_of.desc",
        @Query("limit") limit: Int = 1
    ): Response<List<MoneyScoreSnapshotDto>>

    @GET("money_insights")
    suspend fun getNewInsights(
        @HeaderMap headers: Map<String, String>,
        @Query("user_id") userIdFilter: String,
        @Query("status") statusFilter: String = "eq.new",
        @Query("select") select: String = "*",
        @Query("order") order: String = "created_at.desc"
    ): Response<List<MoneyInsightDto>>

    @GET("money_agent_actions")
    suspend fun getPendingAgentActions(
        @HeaderMap headers: Map<String, String>,
        @Query("user_id") userIdFilter: String,
        @Query("status") statusFilter: String = "eq.pending",
        @Query("select") select: String = "*",
        @Query("order") order: String = "created_at.desc"
    ): Response<List<MoneyAgentActionDto>>

    // -------- Read-only Supabase views --------
    @GET("money_account_balances")
    suspend fun getAccountBalancesView(
        @HeaderMap headers: Map<String, String>,
        @Query("user_id") userIdFilter: String,
        @Query("select") select: String = "*"
    ): Response<List<MoneyAccountBalanceViewDto>>

    @GET("money_goal_progress")
    suspend fun getGoalProgressView(
        @HeaderMap headers: Map<String, String>,
        @Query("user_id") userIdFilter: String,
        @Query("select") select: String = "*"
    ): Response<List<MoneyGoalProgressViewDto>>
}
