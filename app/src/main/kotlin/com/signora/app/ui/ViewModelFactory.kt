package com.signora.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

/** Короткая запись фабрики ViewModel: simpleFactory { MyViewModel(dep) }. */
inline fun <reified VM : ViewModel> simpleFactory(crossinline create: () -> VM) =
    viewModelFactory { initializer { create() } }
