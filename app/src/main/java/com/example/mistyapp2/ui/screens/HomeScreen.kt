package com.example.mistyapp2.ui.screens

import com.example.mistyapp2.R

// Schermata principale: mostra solo il volto di Misty

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

@Composable
fun HomeScreen() {
    Box(
        modifier         = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter            = painterResource(R.drawable.smile),
            contentDescription = "Misty robot face",
            contentScale       = ContentScale.Fit,
            modifier           = Modifier.fillMaxSize()
        )
    }
}
