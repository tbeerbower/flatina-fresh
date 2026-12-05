/** What leaving does to the family itself: it's deleted (you're the last), or the admin role passes on. */
function afterYouLeave(family) {
  const others = family.members.filter((m) => !m.you)
  if (others.length === 0) {
    return ` You're the last one in it, so ${family.name} will be deleted with its meal plan and order history. Its family recipes go back to whoever added them, as private recipes.`
  }
  // Members are listed most senior first
  return family.youAreAdmin ? ` ${others[0].displayName} will become the family admin.` : ''
}

/** What happens when you leave this family (from GET /api/family), in a sentence or two. */
export function leaveWarning(family) {
  return `You'll go back to your own meal plan and stop seeing ${family.name}'s meals and family recipes.${afterYouLeave(family)}`
}

/** What happens when you join another family, given your current family (from GET /api/family). */
export function joinWarning(current, newName) {
  if (!current || current.independent) {
    return `Your own meal plan will be put away while you're in ${newName}. If you leave ${newName}, you get it back as you left it. Your private recipes stay yours.`
  }
  return `You'll leave ${current.name} and stop seeing its meals and family recipes.${afterYouLeave(current)}`
}
