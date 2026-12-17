package com.swordfish.lemuroid.app.mobile.feature.main

/**
 * Session-scoped adapter authority. Background verification and save results cannot
 * publish into a replacement cartridge/view or another profile.
 */
internal class CartlinkAdapterSession {
    data class Ticket internal constructor(val generation: Long, val profileId: String)

    data class Binding internal constructor(
        val ticket: Ticket,
        val adapter: CartlinkEditionAdapters.Adapter,
    )

    private var generation = 0L
    private var pending: Ticket? = null
    private var active: Binding? = null
    private var savedParty: String? = null

    @Synchronized
    fun begin(profileId: String): Ticket {
        invalidate()
        return Ticket(generation, profileId).also { pending = it }
    }

    @Synchronized
    fun invalidate() {
        generation++
        pending = null
        active = null
        savedParty = null
    }

    @Synchronized
    fun bind(
        ticket: Ticket,
        adapter: CartlinkEditionAdapters.Adapter,
    ): Binding? {
        if (pending != ticket) return null
        pending = null
        return Binding(ticket, adapter).also { active = it }
    }

    @Synchronized
    fun binding(profileId: String): Binding? = active?.takeIf { it.ticket.profileId == profileId }

    @Synchronized
    fun current(
        binding: Binding,
        profileId: String,
    ): Boolean = active === binding && binding.ticket.profileId == profileId

    @Synchronized
    fun publishSave(
        binding: Binding,
        snapshot: String?,
    ) {
        if (active === binding) savedParty = snapshot
    }

    @Synchronized
    fun savedParty(profileId: String): String? = savedParty.takeIf { binding(profileId) != null }
}
