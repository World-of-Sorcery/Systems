package me.hektortm.wossystems.systems.dialogs

import me.hektortm.wossystems.condition.Condition

data class ResolvedAnswer(val source: DialogAnswer, val goTo: String?)

/** A page as one player sees it: [lines] already filtered (never empty), [answers] the shown ones. */
data class ResolvedPage(val source: DialogPage, val lines: List<String>, val answers: List<ResolvedAnswer>, val goTo: String?)

/** [startPage] is null only when the dialog has no pages. */
data class ResolvedDialog(val startPage: String?, val pages: List<ResolvedPage>)

/**
 * What one player sees of a dialog, decided once when it opens: lines and answers whose
 * conditions fail are left out, and each go-to list becomes one page id.
 */
object DialogResolver {

    fun resolve(model: DialogModel, passes: (List<Condition>) -> Boolean): ResolvedDialog {
        val pageIds = model.pages.map { it.id }.toSet()

        /** The first branch that passes and names a page, else `otherwise` if it names one. */
        fun pick(branches: List<Branch>, otherwise: String?): String? =
            branches.firstOrNull { it.target in pageIds && passes(it.conditions) }?.target
                ?: otherwise?.takeIf { it in pageIds }

        val pages = model.pages.map { page ->
            val lines = page.lines.filter { passes(it.conditions) }.map { it.text }.ifEmpty { listOf("") }
            val answers = page.answers.filter { passes(it.conditions) }.map { ResolvedAnswer(it, pick(it.branches, it.goTo)) }
            // LuxDialogues turns a page's answers off when the page has a go-to.
            val goTo = if (answers.isEmpty()) pick(page.branches, page.goTo) else null
            ResolvedPage(page, lines, answers, goTo)
        }
        return ResolvedDialog(pick(model.startBranches, null) ?: model.pages.firstOrNull()?.id, pages)
    }
}
