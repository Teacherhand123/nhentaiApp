package com.example.nhentai.ui.feature.search

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.example.nhentai.domain.model.Gallery
import com.example.nhentai.domain.model.Paged

/**
 * Paging source over `GET /search`.
 *
 * Takes a `fetch(page)` lambda rather than the repository itself, so the source
 * has no opinion about where results come from and can be exercised with a plain
 * function in a test.
 */
class SearchPagingSource(
    private val fetch: suspend (page: Int) -> Result<Paged<Gallery>>,
) : PagingSource<Int, Gallery>() {

    override fun getRefreshKey(state: PagingState<Int, Gallery>): Int? {
        // Restart from the page holding the item the user was looking at, so a
        // refresh after scrolling does not jump back to the beginning.
        return state.anchorPosition?.let { anchor ->
            val page = state.closestPageToPosition(anchor)
            page?.prevKey?.plus(1) ?: page?.nextKey?.minus(1)
        }
    }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Gallery> {
        val page = params.key ?: FIRST_PAGE
        return fetch(page).fold(
            onSuccess = { paged ->
                LoadResult.Page(
                    data = paged.items,
                    // Page numbers are 1-based and the response reports a total,
                    // so both ends are known exactly rather than inferred from a
                    // short final page.
                    prevKey = if (page > FIRST_PAGE) page - 1 else null,
                    nextKey = if (page < paged.totalPages) page + 1 else null,
                )
            },
            onFailure = { error ->
                // Surfaced as Error so the list shows a retry affordance. Paging
                // only retries when a load throws, so the failure is wrapped.
                LoadResult.Error(error.asException())
            },
        )
    }

    private fun Throwable.asException(): Exception = this as? Exception ?: Exception(this)

    private companion object {
        const val FIRST_PAGE = 1
    }
}
