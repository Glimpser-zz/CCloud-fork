package com.pira.ccloud.ui.movies

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pira.ccloud.data.model.FilterType
import com.pira.ccloud.data.model.Genre
import com.pira.ccloud.data.model.Movie
import com.pira.ccloud.data.repository.GenreRepository
import com.pira.ccloud.data.repository.MovieRepository
import com.pira.ccloud.utils.LanguageUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MoviesViewModel : ViewModel() {
    private val repository = MovieRepository()
    private val genreRepository = GenreRepository()
    
    var movies by mutableStateOf<List<Movie>>(emptyList())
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
    
    init {
        loadGenres()
        loadMovies()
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
    
    fun loadMovies(page: Int = 0) {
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
                val newMovies = repository.getMovies(page, requestedGenre, requestedSort)
                val filteredMovies = newMovies.filter { movie ->
                    LanguageUtils.shouldDisplayTitle(movie.title) &&
                        (!requestedDubbedOnly || movie.sources.any {
                            it.quality.contains("دوبله پارسی", ignoreCase = true)
                        })
                }

                if (version != requestVersion) return@launch
                canLoadMore = newMovies.isNotEmpty()
                movies = if (page == 0) filteredMovies else movies + filteredMovies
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

    fun loadMoreMovies() {
        if (!isLoading && !isLoadingMore && canLoadMore) {
            loadMovies(currentPage + 1)
        }
    }
    
    fun retry() {
        loadMovies(currentPage)
    }
    
    fun refresh() {
        currentPage = 0
        canLoadMore = true
        loadMovies(0)
    }
}