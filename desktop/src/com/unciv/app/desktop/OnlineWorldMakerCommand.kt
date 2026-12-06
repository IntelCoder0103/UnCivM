package com.unciv.app.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Files
import com.unciv.UncivGame
import com.unciv.logic.online.world.OnlineWorldMaker
import com.unciv.models.metadata.GameSettings
import com.unciv.models.ruleset.RulesetCache
import java.io.File

/** Makes the shared online world file the server serves. `./gradlew desktop:makeOnlineWorld --args="<seed> <file>"` */
internal object OnlineWorldMakerCommand {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 2) { "Usage: makeOnlineWorld <seed> <output file>" }
        Gdx.files = Lwjgl3Files() // file access without a window
        UncivGame.Current = UncivGame(true)
        UncivGame.Current.settings = GameSettings()
        RulesetCache.loadRulesets(true)
        val world = OnlineWorldMaker.make(args[0].toLong())
        val file = File(args[1]).absoluteFile
        file.writeText(OnlineWorldMaker.toJson(world))
        println("World with ${world.slots.size} player hexes and ${world.nations.size} countries written to $file (${file.length() / 1024} KB)")
    }
}
