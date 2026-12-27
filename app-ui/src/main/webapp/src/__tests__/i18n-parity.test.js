/**
 * Guard: the English and French catalogs of the host hold the same keys, so a new text (a tooltip description for
 * instance) is never shown as its raw key in one language.
 */
import { describe, expect, it } from 'vitest'
import en from '../i18n/en.js'
import fr from '../i18n/fr.js'

describe('i18n catalogs', () => {
  it('hold the same keys in English and French', () => {
    expect(Object.keys(fr).filter((k) => !(k in en))).toEqual([])
    expect(Object.keys(en).filter((k) => !(k in fr))).toEqual([])
  })

  it('describe every rich tooltip of the shell in both languages', () => {
    for (const key of ['nav.menuTip', 'nav.refreshTip', 'nav.logoutTip', 'common.dismissTip', 'common.tableToolsTip', 'common.previousPageTip',
      'common.nextPageTip', 'common.closeDialogTip', 'common.closeDialogGuardTip', 'common.clearSearchTip', 'common.rowActionsTip']) {
      expect(en[key], key).toBeTruthy()
      expect(fr[key], key).toBeTruthy()
    }
  })
})
