package com.example.simpledodgegame

import android.os.Bundle
import android.view.Window
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import com.example.simpledodgegame.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Fullscreen, keep screen on while playing
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.gameView.setUiCallbacks(
            onScoreChanged = { score ->
                binding.scoreText.text = getString(R.string.score, score)
            },
            onHighScoreChanged = { best ->
                binding.highScoreText.text = getString(R.string.high_score, best)
            },
            onGameOver = { finalScore ->
                binding.finalScoreText.text = getString(R.string.score, finalScore)
                binding.gameOverPanel.visibility = android.view.View.VISIBLE
            },
            onRestart = {
                binding.gameOverPanel.visibility = android.view.View.GONE
            }
        )

        binding.gameOverPanel.setOnClickListener {
            binding.gameView.restart()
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
