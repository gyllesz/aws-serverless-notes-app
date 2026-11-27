package com.gylles.keeper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gylles.keeper.ui.NotesScreen
import com.gylles.keeper.ui.NotesViewModel
import com.gylles.keeper.ui.theme.KeeperTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KeeperTheme {
                val viewModel: NotesViewModel = hiltViewModel()
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                NotesScreen(
                    state = state,
                    onAdd = viewModel::addNote,
                    onUpdate = viewModel::updateNote,
                    onDelete = viewModel::deleteNote,
                    onRefresh = viewModel::refresh,
                    onMessageShown = viewModel::messageShown,
                    onUndoDelete = viewModel::undoDelete,
                )
            }
        }
    }
}
