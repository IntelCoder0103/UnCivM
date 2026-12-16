package com.unciv.ui.screens.online.land

import com.unciv.ui.screens.online.vassal.VassalTexts
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Align
import com.unciv.Constants
import com.unciv.logic.online.MyCalendar
import com.unciv.ui.components.YearTextUtil
import com.unciv.ui.components.extensions.disable
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.onClick
import com.unciv.ui.popups.Popup
import com.unciv.ui.popups.ToastPopup
import com.unciv.ui.screens.worldscreen.WorldScreen

/**
 * My calendar in my online land: the year, when the next era opens, and the time items to use. Opened from the year in
 * the top bar.
 */
class CalendarPopup(private val screen: WorldScreen, private val mode: LandMode) : Popup(screen) {
    init {
        build()
    }

    private fun build() {
        clear()
        val calendar = mode.calendar ?: return reuseWith("Your calendar is not loaded yet", true)
        addGoodSizedLabel("Your calendar", Constants.headingFontSize).row()
        addGoodSizedLabel(year(calendar.year), 32).padBottom(6f).row()
        val next = CalendarText.nextEra(calendar)
        val nextText = if (next == null) "Every era is open"
            else "The ${next.era} opens in ${year(next.year)}, ${CalendarText.waitText(calendar.now, next.opensAt)}"
        addGoodSizedLabel(nextText, 18).padBottom(16f).row()

        item("Time machine ×${calendar.machines}", withFree("Jump ${calendar.machineYears} years at once", calendar.freeMachines),
            calendar.machines + calendar.freeMachines) { use(LandMode.TimeItem.Machine) }
        item("Accelerator ×${calendar.accelerators}", withFree(acceleratorText(calendar), calendar.freeAccelerators),
            calendar.accelerators + calendar.freeAccelerators) { use(LandMode.TimeItem.Accelerator) }
        item("Research accelerator ×${calendar.researchAccelerators}", researchAcceleratorText(calendar), calendar.researchAccelerators) {
            use(LandMode.TimeItem.ResearchAccelerator)
        }
        addGoodSizedLabel("Gems: [${calendar.gems}]. They pay for techs you give your vassals and taken lands.", 16).padTop(4f).row()

        addGoodSizedLabel("Not while your land is under attack. Never past ${year(calendar.end)}. " +
            "A second accelerator makes the first last longer.", 16).padTop(8f).row()
        addGoodSizedLabel("Get more: gifts from the admin", 16).padTop(4f).row()
        addCloseButton()
    }

    /** Free items go first while I am behind my master, and never past their year */
    private fun withFree(text: String, free: Int) = if (free <= 0) text else "$text\n${VassalTexts.freeText(free)}"

    private fun acceleratorText(calendar: MyCalendar): String {
        val text = "The calendar runs ${calendar.acceleratorSpeed} times faster for ${calendar.acceleratorHours} hours"
        if (calendar.acceleratorUntil <= calendar.now) return text
        return "$text\nRunning now: ends ${CalendarText.waitText(calendar.now, calendar.acceleratorUntil)}"
    }

    private fun researchAcceleratorText(calendar: MyCalendar): String {
        val text = "Research runs ${calendar.researchAcceleratorSpeed} times faster for ${calendar.researchAcceleratorHours} hours"
        if (calendar.researchAcceleratorUntil <= calendar.now) return text
        return "$text\nRunning now: ends ${CalendarText.waitText(calendar.now, calendar.researchAcceleratorUntil)}"
    }

    /** A time item's row: its name and stock, what it does, and Use (off when none are left) */
    private fun item(title: String, text: String, stock: Int, use: () -> Unit) {
        val row = Table()
        val words = Table()
        words.add(title.toLabel(fontSize = 22)).left().row()
        words.add(text.toLabel(fontSize = 16).apply { wrap = true; setAlignment(Align.left) }).width(stageToShowOn.width / 2 - 140f).left()
        row.add(words).growX().left()
        val button = "Use".toTextButton()
        if (stock <= 0) button.disable()
        else button.onClick {
            button.disable()
            use()
        }
        row.add(button).padLeft(16f).minWidth(100f)
        add(row).width(stageToShowOn.width / 2).padBottom(12f).row()
    }

    private fun use(item: LandMode.TimeItem) {
        mode.useItem(item) { problem ->
            if (problem != null) ToastPopup(problem, screen, 4000)
            build()
        }
    }

    private fun year(year: Int) = YearTextUtil.toYearText(year, false)
}
