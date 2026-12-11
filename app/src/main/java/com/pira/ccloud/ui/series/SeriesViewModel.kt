package com.pira.ccloud.ui.series

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pira.ccloud.data.model.FilterType
import com.pira.ccloud.data.model.Genre
import com.pira.ccloud.data.model.Series
import com.pira.ccloud.data.repository.GenreRepository
import com.pira.ccloud.data.repository.SeriesRepository
import com.pira.ccloud.utils.LanguageUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.pira.ccloud.data.repository.SeasonsRepository

class SeriesViewModel : ViewModel() {
    private val repository = SeriesRepository()
    private val genreRepository = GenreRepository()
    
    var series by mutableStateOf<List<Series>>(emptyList())
        private set
    
    var isLoading by mutableStateOf(false)
        private set
    
    var isLoadingMore by mutableStateOf(false)
        private set
    
    var errorMessage by mutableStateOf<String?>(null)
        private set
    
    var currentPage by mutableStateOf(0)
        private set
    
    var canLoadMore by mutableStateOf(true)
        private set
    
    var genres by mutableStateOf<List<Genre>>(emptyList())
        private set
    
    var selectedGenreId by mutableStateOf(0)
        private set
    
    var selectedFilterType by mutableStateOf(FilterType.DEFAULT)
        private set

    var dubbedOnly by mutableStateOf(false)
        private set

    private var loadJob: Job? = null
    private var requestVersion = 0
    private val seasonsRepository = SeasonsRepository()
    
    init {
        loadGenres()
        loadSeries()
    }
    
    fun loadGenres() {
        viewModelScope.launch {
            try {
                genres = genreRepository.getGenres()
            } catch (e: Exception) {
                errorMessage = e.message
            }
        }
    }
    
    fun selectGenre(genreId: Int) {
        if (selectedGenreId != genreId) {
            selectedGenreId = genreId
            refresh()
        }
    }
    
    fun selectFilterType(filterType: FilterType) {
        if (selectedFilterType != filterType) {
            selectedFilterType = filterType
            refresh()
        }
    }

    fun updateDubbedOnlyFilter(enabled: Boolean) {
        if (dubbedOnly != enabled) {
            dubbedOnly = enabled
            refresh()
        }
    }
    
    fun loadSeries(page: Int = 0) {
        loadJob?.cancel()
        val version = ++requestVersion
        loadJob = viewModelScope.launch {
            try {
                if (page == 0) {
                    isLoading = true
                    canLoadMore = true
                } else {
                    isLoadingMore = true
                }
                errorMessage = null

                val requestedGenre = selectedGenreId
                val requestedSort = selectedFilterType
                val requestedDubbedOnly = dubbedOnly
                val newSeries = repository.getSeries(page, requestedGenre, requestedSort)
                val titleFiltered = newSeries.filter { item ->
                    LanguageUtils.shouldDisplayTitle(item.title)
                }

                val filteredSeries = if (!requestedDubbedOnly) {
                    titleFiltered
                } else {
                    val semaphore = Semaphore(4)
                    titleFiltered.map { item ->
                        async {
                            semaphore.withPermit {
                                try {
                                    val seasons = seasonsRepository.getSeasons(item.id)
                                    item.takeIf {
                                        seasons.any { season ->
                                            season.episodes.any { episode ->
                                                episode.sources.any { source ->
                                                    source.quality.contains("دوبله پارسی", ignoreCase = true)
                                                }
                                            }
                                        }
                                    }
                                } catch (_: Exception) {
                                    null
                                }
                            }
                        }
                    }.awaitAll().filterNotNull()
                }

                if (version != requestVersion) return@launch
                canLoadMore = newSeries.isNotEmpty()
                series = if (page == 0) filteredSeries else series + filteredSeries
                currentPage = page
            } catch (e: Exception) {
                if (version == requestVersion) errorMessage = e.message
            } finally {
                if (version == requestVersion) {
                    isLoading = false
                    isLoadingMore = false
                }
            }
        }
    }

    fun loadMoreSeries() {
        if (!isLoading && !isLoadingMore && canLoadMore) {
            loadSeries(currentPage + 1)
        }
    }
    
    fun retry() {
        loadSeries(currentPage)
    }
    
    fun refresh() {
        currentPage = 0
        canLoadMore = true
        loadSeries(0)
    }
}