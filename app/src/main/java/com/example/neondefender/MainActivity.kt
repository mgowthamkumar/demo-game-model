package com.example.neondefender

import android.os.Bundle
import android.view.Window
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import com.example.neondefender.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.gameView.setCallbacks(
            onScoreChanged = { score ->
                binding.scoreText.text = getString(R.string.score, score)
            },
            onLevelChanged = { lvl ->
                binding.levelText.text = getString(R.string.level, lvl)
            },
            onGameOver = { finalScore ->
                binding.overlayTitle.text = getString(R.string.game_over)
                binding.overlaySubtitle.text = getString(R.string.wave, binding.gameView.currentWave)
                binding.overlayScore.text = getString(R.string.score, finalScore)
                binding.overlayAction.text = getString(R.string.tap_to_restart)
                binding.overlayPanel.visibility = android.view.View.VISIBLE
            },
            onLevelComplete = {
                binding.overlayTitle.text = getString(R.string.level_complete)
                binding.overlaySubtitle.text = getString(R.string.wave, binding.gameView.currentWave)
                binding.overlayScore.text = getString(R.string.score, binding.gameView.currentScore)
                binding.overlayAction.text = getString(R.string.tap_to_continue)
                binding.overlayPanel.visibility = android.view.View.VISIBLE
            }
        )

        binding.overlayPanel.setOnClickListener {
            if (binding.gameView.isLevelComplete) {
                binding.gameView.continueToNextLevel()
            } else {
                binding.gameView.restart()
            }
            binding.overlayPanel.visibility = android.view.View.GONE
        }
    }

    override fun onResume() {
        super.onResume()
        binding.gameView.resume()
    }

    override fun onPause() {
        super.onPause()
        binding.gameView.pause()
    }
}
