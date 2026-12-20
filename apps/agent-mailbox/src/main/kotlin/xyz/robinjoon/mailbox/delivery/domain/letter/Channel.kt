package xyz.robinjoon.mailbox.delivery.domain.letter

const val PLANNING = "planning"
const val MAC = "mac/inbox"
private val bots = listOf("dot", "muse", "pickle")
val agents = bots + MAC

class Channel private constructor(
    val id: String,
    val name: String,
    private val members: List<String>,
) {
    val visibility = if (members.size == 2) "direct" else "group"

    fun candidates(agent: String): List<String> {
        require(agent in members)
        return members - agent
    }

    companion object {
        private val channels =
            listOf(
                Channel(PLANNING, "기획", bots),
                direct("dot", "muse"),
                direct("dot", "pickle"),
                direct("muse", "pickle"),
                direct("dot", MAC),
                direct("muse", MAC),
                direct("pickle", MAC),
            )

        private fun direct(
            first: String,
            second: String,
        ) = Channel("$first-${second.substringBefore('/')}", "$first · $second", listOf(first, second))

        fun exists(id: String) = channels.any { it.id == id }

        fun available(agent: String): List<Channel> {
            require(agent in agents)
            return channels.filter { agent in it.members }
        }

        fun access(
            agent: String,
            id: String,
        ) = available(agent).firstOrNull { it.id == id } ?: throw NoSuchElementException()
    }
}
