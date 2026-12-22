import type { User } from './api'

/** Where each role lands after signing in: its own workspace. */
export function homeFor(role: User['role']): string {
  switch (role) {
    case 'ADMIN':
      return '/admin'
    case 'ORGANIZER':
      return '/organizer'
    default:
      return '/'
  }
}
